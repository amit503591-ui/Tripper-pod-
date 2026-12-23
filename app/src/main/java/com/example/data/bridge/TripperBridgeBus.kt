package com.example.data.bridge

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.ExternalNavUpdate
import com.example.domain.model.GeoPoint
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.NowPlayingHud
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-level event bus bridging Android's NotificationListenerService, MediaSessionManager,
 * and AudioManager to TripperViewModel for:
 *  - Google Maps / Mappls / Waze live turn-by-turn mirroring (online & offline)
 *  - Non-interrupting Caller Name HUD + 1-tap Answer / Decline
 *  - Non-interrupting Music Now-Playing & transport controls
 */
object TripperBridgeBus {

    private val _isBridgeConnected = MutableStateFlow(false)
    val isBridgeConnected: StateFlow<Boolean> = _isBridgeConnected.asStateFlow()

    private val _externalNav = MutableStateFlow<ExternalNavUpdate?>(null)
    val externalNav: StateFlow<ExternalNavUpdate?> = _externalNav.asStateFlow()

    private val _incomingCall = MutableStateFlow<IncomingCallHud?>(null)
    val incomingCall: StateFlow<IncomingCallHud?> = _incomingCall.asStateFlow()

    private val _nowPlaying = MutableStateFlow(NowPlayingHud())
    val nowPlaying: StateFlow<NowPlayingHud> = _nowPlaying.asStateFlow()

    @Volatile
    private var answerPendingIntent: PendingIntent? = null

    @Volatile
    private var declinePendingIntent: PendingIntent? = null

    @Volatile
    private var mediaControlCallback: ((MediaCommand) -> Unit)? = null

    enum class MediaCommand { PLAY_PAUSE, NEXT, PREVIOUS }

    fun setBridgeConnected(connected: Boolean) {
        _isBridgeConnected.value = connected
        if (!connected) {
            _externalNav.value = null
            _incomingCall.value = null
            answerPendingIntent = null
            declinePendingIntent = null
        }
    }

    fun publishExternalNav(update: ExternalNavUpdate?) {
        _externalNav.value = update
    }

    fun publishIncomingCall(
        hud: IncomingCallHud?,
        answerAction: PendingIntent? = null,
        declineAction: PendingIntent? = null
    ) {
        answerPendingIntent = answerAction
        declinePendingIntent = declineAction
        _incomingCall.value = hud
    }

    fun publishNowPlaying(hud: NowPlayingHud) {
        _nowPlaying.value = hud
    }

    fun registerMediaController(callback: ((MediaCommand) -> Unit)?) {
        mediaControlCallback = callback
    }

    fun triggerAnswerCall(): Boolean {
        val pi = answerPendingIntent ?: return false
        return try {
            pi.send()
            _incomingCall.value = _incomingCall.value?.copy(
                subtitle = "Call Active",
                isOngoing = true,
                canAnswer = false
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun triggerDeclineCall(): Boolean {
        val pi = declinePendingIntent ?: return false
        return try {
            pi.send()
            _incomingCall.value = null
            answerPendingIntent = null
            declinePendingIntent = null
            true
        } catch (_: Exception) {
            false
        }
    }

    fun dismissCallOverlay() {
        _incomingCall.value = null
    }

    fun dispatchMediaCommand(context: Context, command: MediaCommand) {
        val activeCallback = mediaControlCallback
        if (activeCallback != null) {
            activeCallback(command)
            return
        }
        // Fallback: dispatch standard Android hardware media key event via AudioManager
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val keyCode = when (command) {
            MediaCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expected = ComponentName(context, TripperBridgeNotificationService::class.java)
        return flat.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /**
     * Launches turn-by-turn navigation directly in Google Maps, Mappls (MapmyIndia), or Waze
     * while TripperBridgeNotificationService mirrors its turn prompts to the Tripper Pod.
     */
    fun launchExternalNavigationApp(
        context: Context,
        source: ExternalNavSource,
        destination: GeoPoint,
        destinationName: String
    ): Boolean {
        if (!destination.latitude.isFinite() || !destination.longitude.isFinite()) return false
        val encodedName = Uri.encode(destinationName)
        val intents = when (source) {
            ExternalNavSource.GOOGLE_MAPS -> listOf(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("google.navigation:q=${destination.latitude},${destination.longitude}")
                ).setPackage("com.google.android.apps.maps")
            )
            ExternalNavSource.MAPPLS -> listOf(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:${destination.latitude},${destination.longitude}?q=${destination.latitude},${destination.longitude}($encodedName)")
                ).setPackage("com.mmi.maps"),
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:${destination.latitude},${destination.longitude}?q=$encodedName")
                ).setPackage("com.mapmyindia.mmi")
            )
            ExternalNavSource.WAZE -> listOf(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://waze.com/ul?ll=${destination.latitude},${destination.longitude}&navigate=yes")
                ).setPackage("com.waze")
            )
            ExternalNavSource.BUILT_IN -> emptyList()
        }

        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }
}
