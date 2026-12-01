package com.example.data.bridge

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.ExternalNavUpdate
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.ManeuverType
import com.example.domain.model.NowPlayingHud
import java.util.Locale

/**
 * Real Android NotificationListenerService that bridges:
 *  1. Google Maps, Mappls (MapmyIndia), and Waze turn-by-turn notifications (both online & offline)
 *  2. Incoming call notifications (caller name + Answer/Decline actions without leaving nav)
 *  3. Active MediaSessionManager playback (Spotify, YT Music, local audio) without interrupting nav
 */
class TripperBridgeNotificationService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindBestMediaController(controllers.orEmpty())
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentMedia()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentMedia()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        TripperBridgeBus.setBridgeConnected(true)
        initMediaSessions()
        // Inspect already-active notifications (e.g. if Google Maps/Waze/Mappls is already running)
        try {
            activeNotifications?.forEach { inspectNotification(it) }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        releaseMediaSessions()
        TripperBridgeBus.setBridgeConnected(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        inspectNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName.orEmpty()
        if (matchExternalNavSource(pkg) != null) {
            if (TripperBridgeBus.externalNav.value?.source == matchExternalNavSource(pkg)) {
                TripperBridgeBus.publishExternalNav(null)
            }
        }
        val currentCall = TripperBridgeBus.incomingCall.value
        if (currentCall != null && currentCall.notificationKey == sbn.key) {
            TripperBridgeBus.publishIncomingCall(null)
        }
    }

    private fun inspectNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName.orEmpty()
        val notification = sbn.notification ?: return

        // 1. Check Google Maps / Mappls / Waze live turn-by-turn notification
        val navSource = matchExternalNavSource(pkg)
        if (navSource != null) {
            parseExternalNavNotification(navSource, notification)?.let {
                TripperBridgeBus.publishExternalNav(it)
            }
            return
        }

        // 2. Check Incoming / Active Call notification
        if (isCallNotification(notification, pkg)) {
            parseCallNotification(sbn.key, notification)?.let { (hud, answerPi, declinePi) ->
                TripperBridgeBus.publishIncomingCall(hud, answerPi, declinePi)
            }
        }
    }

    private fun matchExternalNavSource(pkg: String): ExternalNavSource? = when (pkg) {
        "com.google.android.apps.maps" -> ExternalNavSource.GOOGLE_MAPS
        "com.mmi.maps", "com.mapmyindia.mmi" -> ExternalNavSource.MAPPLS
        "com.waze" -> ExternalNavSource.WAZE
        else -> null
    }

    private fun parseExternalNavNotification(
        source: ExternalNavSource,
        notification: Notification
    ): ExternalNavUpdate? {
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()

        val combined = listOf(title, text, bigText, subText).filter { it.isNotBlank() }.joinToString(" · ")
        if (combined.isBlank()) return null

        // Ignore generic non-navigation promo notifications from Maps/Waze
        val isNavCategory = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            notification.category == Notification.CATEGORY_NAVIGATION
        val looksLikeNav = notification.flags and Notification.FLAG_ONGOING_EVENT != 0 ||
            isNavCategory ||
            DISTANCE_REGEX.containsMatchIn(combined)
        if (!looksLikeNav) return null

        val distanceMatch = DISTANCE_REGEX.find(combined)
        val distanceMeters = parseDistanceMeters(distanceMatch)
        val distanceText = distanceMatch?.value ?: ""

        val maneuver = inferManeuverFromText(combined)
        val etaMin = parseEtaMinutes(subText.ifBlank { combined })
        val roadName = extractRoadLabel(title, text)

        return ExternalNavUpdate(
            source = source,
            maneuver = maneuver,
            distanceMeters = distanceMeters,
            distanceText = distanceText,
            roadName = roadName,
            instruction = title.ifBlank { text }.ifBlank { maneuver.shortLabel },
            etaText = subText,
            etaMinutes = etaMin,
            remainingDistanceMeters = parseRemainingDistanceMeters(subText, distanceMeters)
        )
    }

    private fun isCallNotification(notification: Notification, pkg: String): Boolean {
        if (notification.category == Notification.CATEGORY_CALL) return true
        val lowerPkg = pkg.lowercase(Locale.US)
        val isDialer = lowerPkg.contains("dialer") || lowerPkg.contains("telecom") ||
            lowerPkg.contains("incallui") || lowerPkg.contains("whatsapp") || lowerPkg.contains("phone")
        if (!isDialer) return false
        val actions = notification.actions.orEmpty()
        return actions.any { act ->
            val label = act.title?.toString()?.lowercase(Locale.US).orEmpty()
            label.contains("answer") || label.contains("accept") ||
                label.contains("decline") || label.contains("hang up")
        }
    }

    private fun parseCallNotification(
        key: String,
        notification: Notification
    ): Triple<IncomingCallHud, PendingIntent?, PendingIntent?>? {
        val extras = notification.extras ?: return null
        val caller = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() } ?: "Incoming Caller"
        val subtitle = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?.takeIf { it.isNotBlank() } ?: "Incoming Call"

        var answerPi: PendingIntent? = null
        var declinePi: PendingIntent? = null

        notification.actions.orEmpty().forEach { action ->
            val label = action.title?.toString()?.lowercase(Locale.US).orEmpty()
            when {
                label.contains("answer") || label.contains("accept") -> answerPi = action.actionIntent
                label.contains("decline") || label.contains("reject") ||
                    label.contains("hang") || label.contains("end") -> declinePi = action.actionIntent
            }
        }

        val isOngoing = answerPi == null && (subtitle.lowercase(Locale.US).contains("ongoing") ||
            subtitle.lowercase(Locale.US).contains("in call") || declinePi != null)

        val hud = IncomingCallHud(
            callerName = caller,
            subtitle = subtitle,
            isOngoing = isOngoing,
            canAnswer = answerPi != null,
            canDecline = declinePi != null,
            notificationKey = key
        )
        return Triple(hud, answerPi, declinePi)
    }

    private fun initMediaSessions() {
        val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        mediaSessionManager = mgr
        val component = ComponentName(this, TripperBridgeNotificationService::class.java)
        try {
            mgr.addOnActiveSessionsChangedListener(sessionListener, component)
            bindBestMediaController(mgr.getActiveSessions(component))
            TripperBridgeBus.registerMediaController { cmd ->
                val ctrl = activeMediaController ?: return@registerMediaController
                val controls = ctrl.transportControls
                when (cmd) {
                    TripperBridgeBus.MediaCommand.PLAY_PAUSE -> {
                        val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                        if (playing) controls.pause() else controls.play()
                    }
                    TripperBridgeBus.MediaCommand.NEXT -> controls.skipToNext()
                    TripperBridgeBus.MediaCommand.PREVIOUS -> controls.skipToPrevious()
                }
            }
        } catch (_: SecurityException) {
        }
    }

    private fun bindBestMediaController(controllers: List<MediaController>) {
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()

        activeMediaController?.registerCallback(mediaCallback)
        publishCurrentMedia()
    }

    private fun publishCurrentMedia() {
        val ctrl = activeMediaController
        if (ctrl == null) {
            TripperBridgeBus.publishNowPlaying(NowPlayingHud(hasActiveSession = false))
            return
        }
        val meta = ctrl.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
        val isPlaying = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
        val pkgName = ctrl.packageName.orEmpty().substringAfterLast('.')
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }

        TripperBridgeBus.publishNowPlaying(
            NowPlayingHud(
                title = title.ifBlank { "Audio Session" },
                artist = artist,
                appName = pkgName,
                isPlaying = isPlaying,
                hasActiveSession = title.isNotBlank() || isPlaying
            )
        )
    }

    private fun releaseMediaSessions() {
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = null
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
        } catch (_: Exception) {
        }
        TripperBridgeBus.registerMediaController(null)
    }

    companion object {
        private val DISTANCE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(km|m|mi|ft|yd)\b""", RegexOption.IGNORE_CASE)
        private val ETA_MIN_REGEX = Regex("""(\d+)\s*(?:hr|h)\s*(\d+)?\s*(?:min|m)?|(\d+)\s*(?:min|mins)\b""", RegexOption.IGNORE_CASE)

        fun inferManeuverFromText(text: String): ManeuverType {
            val lower = text.lowercase(Locale.US)
            return when {
                lower.contains("arrived") || lower.contains("destination") -> ManeuverType.ARRIVE
                lower.contains("rerout") || lower.contains("recalculat") -> ManeuverType.REROUTING
                lower.contains("u-turn") || lower.contains("uturn") || lower.contains("make a u") -> ManeuverType.U_TURN_LEFT
                lower.contains("roundabout") || lower.contains("rotary") || lower.contains("circle") -> ManeuverType.ROUNDABOUT
                lower.contains("sharp right") -> ManeuverType.SHARP_RIGHT
                lower.contains("sharp left") -> ManeuverType.SHARP_LEFT
                lower.contains("slight right") || lower.contains("keep right") || lower.contains("bear right") -> ManeuverType.SLIGHT_RIGHT
                lower.contains("slight left") || lower.contains("keep left") || lower.contains("bear left") -> ManeuverType.SLIGHT_LEFT
                lower.contains("right") -> ManeuverType.RIGHT
                lower.contains("left") -> ManeuverType.LEFT
                lower.contains("merge") -> ManeuverType.MERGE
                else -> ManeuverType.STRAIGHT
            }
        }

        private fun parseDistanceMeters(match: MatchResult?): Double {
            if (match == null) return 0.0
            val value = match.groupValues[1].toDoubleOrNull() ?: return 0.0
            return when (match.groupValues[2].lowercase(Locale.US)) {
                "km" -> value * 1000.0
                "mi" -> value * 1609.344
                "ft" -> value * 0.3048
                "yd" -> value * 0.9144
                else -> value
            }
        }

        private fun parseRemainingDistanceMeters(subText: String, fallback: Double): Double {
            val match = DISTANCE_REGEX.find(subText)
            val parsed = parseDistanceMeters(match)
            return if (parsed > 0.0) parsed else fallback
        }

        private fun parseEtaMinutes(text: String): Int {
            val match = ETA_MIN_REGEX.find(text) ?: return 1
            val hrs = match.groupValues[1].toIntOrNull()
            val minsAfterHr = match.groupValues[2].toIntOrNull() ?: 0
            val pureMins = match.groupValues[3].toIntOrNull()
            return when {
                hrs != null -> (hrs * 60 + minsAfterHr).coerceAtLeast(1)
                pureMins != null -> pureMins.coerceAtLeast(1)
                else -> 1
            }
        }

        private fun extractRoadLabel(title: String, text: String): String {
            val candidate = if (text.isNotBlank() && !DISTANCE_REGEX.matches(text)) text else title
            return candidate
                .replace(DISTANCE_REGEX, "")
                .replace("·", " ")
                .trim()
                .ifBlank { title.ifBlank { "External Navigation" } }
        }
    }
}
