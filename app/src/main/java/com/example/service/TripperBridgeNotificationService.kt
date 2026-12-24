package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.bridge.TripperBridgeBus
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.ExternalNavUpdate
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.ManeuverType
import com.example.domain.model.NowPlayingHud
import java.util.Locale
import java.util.regex.Pattern

/**
 * Notification Listener bridge that mirrors:
 *  1. Incoming caller names (Dialer / WhatsApp / Telegram) to Tripper Pod (`0x10 0x12`)
 *  2. Turn-by-turn navigation updates from Google Maps, Mappls (MapmyIndia), and Waze
 *  3. Active media now-playing metadata
 *
 * Note: Requires user-granted Notification Access in Android Settings.
 * On Android 13+ sideloaded APKs, users may need to tap App Info -> More -> Allow restricted settings first.
 */
class TripperBridgeNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        TripperBridgeBus.setBridgeConnected(true)
        runCatching {
            activeNotifications?.forEach { sbn -> processNotification(sbn) }
        }
    }

    override fun onListenerDisconnected() {
        TripperBridgeBus.setBridgeConnected(false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        processNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val currentCall = TripperBridgeBus.incomingCall.value
        if (currentCall != null && currentCall.notificationKey == sbn.key) {
            TripperBridgeBus.publishIncomingCall(null)
        }
        val source = matchExternalNavSource(pkg)
        if (source != null) {
            val currentNav = TripperBridgeBus.externalNav.value
            if (currentNav?.source == source) {
                TripperBridgeBus.publishExternalNav(null)
            }
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        // 1. Incoming / ongoing call notifications (caller name)
        if (notification.category == Notification.CATEGORY_CALL || isKnownCallPackage(pkg, notification)) {
            handleCallNotification(sbn, notification)
            return
        }

        // 2. External turn-by-turn navigation apps (Google Maps / Mappls / Waze)
        val navSource = matchExternalNavSource(pkg)
        if (navSource != null) {
            handleExternalNavNotification(navSource, extras)
            return
        }

        // 3. Now-playing media metadata
        val isMedia = notification.category == Notification.CATEGORY_TRANSPORT ||
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        if (isMedia) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (title.isNotBlank()) {
                TripperBridgeBus.publishNowPlaying(
                    NowPlayingHud(
                        title = title,
                        artist = artist,
                        appName = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() },
                        isPlaying = true,
                        hasActiveSession = true
                    )
                )
            }
        }
    }

    private fun handleCallNotification(sbn: StatusBarNotification, notification: Notification) {
        val extras = notification.extras ?: return
        val callerName = extractCallerName(extras)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (callerName.isBlank()) return

        var answerIntent: PendingIntent? = null
        var declineIntent: PendingIntent? = null
        notification.actions?.forEach { action ->
            val label = action.title?.toString()?.lowercase(Locale.ROOT).orEmpty()
            when {
                answerIntent == null && (label.contains("answer") || label.contains("accept") || label.contains("pick")) ->
                    answerIntent = action.actionIntent
                declineIntent == null && (label.contains("decline") || label.contains("reject") || label.contains("hang") || label.contains("end")) ->
                    declineIntent = action.actionIntent
            }
        }

        val ongoing = text.contains("ongoing", ignoreCase = true) ||
            text.contains("active", ignoreCase = true) ||
            (answerIntent == null && (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 && text.contains(":"))

        TripperBridgeBus.publishIncomingCall(
            hud = IncomingCallHud(
                callerName = callerName,
                subtitle = if (ongoing) "Call Active" else text.ifBlank { "Incoming Call" },
                isOngoing = ongoing,
                canAnswer = answerIntent != null,
                canDecline = declineIntent != null,
                notificationKey = sbn.key
            ),
            answerAction = answerIntent,
            declineAction = declineIntent
        )
    }

    private fun handleExternalNavNotification(
        source: ExternalNavSource,
        extras: android.os.Bundle
    ) {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val parsed = parseExternalNavText(
            source = source,
            title = title,
            text = bigText.ifBlank { text },
            subText = subText
        ) ?: return
        TripperBridgeBus.publishExternalNav(parsed)
    }

    private fun extractCallerName(extras: android.os.Bundle): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                extras.getParcelable(Notification.EXTRA_CALL_PERSON, android.app.Person::class.java)
                    ?.name?.toString()?.trim()
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, android.app.Person::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelableArrayList<android.app.Person>(Notification.EXTRA_PEOPLE_LIST)
                }
                list?.firstOrNull()?.name?.toString()?.trim()
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        return title
    }

    private fun isKnownCallPackage(pkg: String, notification: Notification): Boolean {
        if (notification.fullScreenIntent == null) return false
        val p = pkg.lowercase(Locale.ROOT)
        return p.contains("dialer") || p.contains("telecom") || p.contains("incallui") ||
            p.contains("whatsapp") || p.contains("telegram") || p.contains("signal")
    }

    companion object {
        private val DIST_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(km|m|mi|ft)\\b", Pattern.CASE_INSENSITIVE)
        private val ETA_MIN_PATTERN = Pattern.compile("(\\d+)\\s*min", Pattern.CASE_INSENSITIVE)
        private val ETA_HR_MIN_PATTERN = Pattern.compile("(\\d+)\\s*h(?:r|rs)?\\s*(\\d+)?\\s*m?", Pattern.CASE_INSENSITIVE)

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, TripperBridgeNotificationService::class.java)
            return flat.split(':').any { entry ->
                val cn = ComponentName.unflattenFromString(entry)
                cn != null && cn.packageName == target.packageName && cn.className == target.className
            }
        }

        fun matchExternalNavSource(packageName: String): ExternalNavSource? {
            val lower = packageName.lowercase(Locale.ROOT)
            return ExternalNavSource.entries.firstOrNull { source ->
                source != ExternalNavSource.BUILT_IN &&
                    source.packageNames.any { it.equals(lower, ignoreCase = true) }
            }
        }

        /**
         * Parses turn-by-turn text posted by Google Maps / Mappls / Waze notifications into
         * a structured [ExternalNavUpdate] suitable for sending to the Tripper Pod.
         */
        fun parseExternalNavText(
            source: ExternalNavSource,
            title: String,
            text: String,
            subText: String
        ): ExternalNavUpdate? {
            val combined = listOf(title, text, subText).filter { it.isNotBlank() }.joinToString(" · ")
            if (combined.isBlank()) return null
            // Ignore non-navigation idle prompts (e.g. "Review this place")
            val lower = combined.lowercase(Locale.ROOT)
            if (lower.contains("review") || lower.contains("photo") || lower.contains("traffic nearby")) {
                return null
            }

            val titleManeuver = detectManeuver(title.lowercase(Locale.ROOT))
            val maneuver = if (titleManeuver != ManeuverType.STRAIGHT) titleManeuver else detectManeuver(lower)
            val turnDistMeters = parseDistanceMeters(title) ?: parseDistanceMeters(text) ?: 0.0
            val distText = extractDistanceLabel(title) ?: extractDistanceLabel(text) ?: ""
            val etaMinutes = parseEtaMinutes(subText) ?: parseEtaMinutes(text) ?: parseEtaMinutes(combined) ?: 0
            val remainingMeters = parseDistanceMeters(subText) ?: turnDistMeters
            val roadName = text.ifBlank { title }.take(40)
            val instruction = title.ifBlank { text }.take(64)

            if (turnDistMeters <= 0.0 && maneuver == ManeuverType.STRAIGHT && etaMinutes == 0 && subText.isBlank()) {
                return null
            }

            return ExternalNavUpdate(
                source = source,
                maneuver = maneuver,
                distanceMeters = turnDistMeters,
                distanceText = distText,
                roadName = roadName,
                instruction = instruction,
                etaText = subText,
                etaMinutes = etaMinutes,
                remainingDistanceMeters = remainingMeters
            )
        }

        fun parseDistanceMeters(raw: String): Double? {
            if (raw.isBlank()) return null
            val m = DIST_PATTERN.matcher(raw)
            if (!m.find()) return null
            val value = m.group(1)?.replace(',', '.')?.toDoubleOrNull() ?: return null
            return when (m.group(2)?.lowercase(Locale.ROOT)) {
                "km" -> value * 1000.0
                "mi" -> value * 1609.344
                "ft" -> value * 0.3048
                else -> value
            }
        }

        private fun extractDistanceLabel(raw: String): String? {
            if (raw.isBlank()) return null
            val m = DIST_PATTERN.matcher(raw)
            return if (m.find()) "${m.group(1)} ${m.group(2)}" else null
        }

        fun parseEtaMinutes(raw: String): Int? {
            if (raw.isBlank()) return null
            val hrMatch = ETA_HR_MIN_PATTERN.matcher(raw)
            if (hrMatch.find()) {
                val hrs = hrMatch.group(1)?.toIntOrNull() ?: 0
                val mins = hrMatch.group(2)?.toIntOrNull() ?: 0
                if (hrs > 0) return hrs * 60 + mins
            }
            val minMatch = ETA_MIN_PATTERN.matcher(raw)
            return if (minMatch.find()) minMatch.group(1)?.toIntOrNull() else null
        }

        fun detectManeuver(lowerText: String): ManeuverType = when {
            lowerText.contains("arrived") || lowerText.contains("destination") -> ManeuverType.ARRIVE
            lowerText.contains("u-turn") && lowerText.contains("left") -> ManeuverType.U_TURN_LEFT
            lowerText.contains("u-turn") || lowerText.contains("make a u") -> ManeuverType.U_TURN_RIGHT
            lowerText.contains("roundabout") || lowerText.contains("rotary") -> ManeuverType.ROUNDABOUT
            lowerText.contains("sharp left") -> ManeuverType.SHARP_LEFT
            lowerText.contains("sharp right") -> ManeuverType.SHARP_RIGHT
            lowerText.contains("slight left") || lowerText.contains("keep left") -> ManeuverType.SLIGHT_LEFT
            lowerText.contains("slight right") || lowerText.contains("keep right") -> ManeuverType.SLIGHT_RIGHT
            lowerText.contains("fork left") -> ManeuverType.FORK_LEFT
            lowerText.contains("fork right") -> ManeuverType.FORK_RIGHT
            lowerText.contains("turn left") || lowerText.contains(" left ") -> ManeuverType.LEFT
            lowerText.contains("turn right") || lowerText.contains(" right ") -> ManeuverType.RIGHT
            lowerText.contains("merge") -> ManeuverType.MERGE
            lowerText.contains("rerout") -> ManeuverType.REROUTING
            else -> ManeuverType.STRAIGHT
        }
    }
}
