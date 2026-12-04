package com.example.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.domain.model.ManeuverType
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * On-device Android TextToSpeech guidance engine designed for Bluetooth helmet intercoms.
 * Uses USAGE_ASSISTANCE_NAVIGATION_GUIDANCE + AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK so helmet
 * music lowers smoothly during spoken turns and returns automatically. Zero permissions required.
 */
class VoicePromptEngine(appContext: Context) {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val isReady = AtomicBoolean(false)
    private var tts: TextToSpeech? = null
    private var lastSpokenKey: String = ""
    private var lastSpokenAtMs: Long = 0L
    private var activeFocusRequest: AudioFocusRequest? = null

    private val navAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching {
                        tts?.setAudioAttributes(navAudioAttributes)
                        val langResult = tts?.setLanguage(Locale.getDefault())
                        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.setLanguage(Locale.US)
                        }
                        tts?.setSpeechRate(1.02f)
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit
                            override fun onDone(utteranceId: String?) {
                                abandonAudioFocus()
                            }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                abandonAudioFocus()
                            }
                            override fun onError(utteranceId: String?, errorCode: Int) {
                                abandonAudioFocus()
                            }
                        })
                        isReady.set(true)
                    }
                }
            }
        }
    }

    fun announceTurnIfNeeded(
        stepKey: String,
        maneuver: ManeuverType,
        distanceMeters: Double,
        roadName: String,
        useImperialUnits: Boolean,
        enabled: Boolean
    ) {
        if (!enabled || !isReady.get()) return
        val bucket = when {
            maneuver == ManeuverType.ARRIVE -> "arrive"
            distanceMeters <= 80.0 -> "now"
            distanceMeters <= 320.0 -> "300"
            distanceMeters <= 850.0 -> "800"
            else -> return
        }
        val key = "$stepKey|$bucket|${maneuver.name}"
        if (key == lastSpokenKey) return
        val now = System.currentTimeMillis()
        if (now - lastSpokenAtMs < 4_000L && bucket != "now" && bucket != "arrive") return

        val spoken = formatTurnPhrase(maneuver, distanceMeters, roadName, useImperialUnits, bucket)
        lastSpokenKey = key
        lastSpokenAtMs = now
        speak(spoken, utteranceId = "nav_$now")
    }

    fun announceSpeedWarning(limitText: String, enabled: Boolean) {
        if (!enabled || !isReady.get()) return
        val now = System.currentTimeMillis()
        if (now - lastSpokenAtMs < 12_000L) return
        lastSpokenAtMs = now
        speak("Slow down. Speed limit $limitText.", utteranceId = "spd_$now")
    }

    fun announceSimple(message: String, enabled: Boolean) {
        if (!enabled || !isReady.get() || message.isBlank()) return
        val now = System.currentTimeMillis()
        lastSpokenAtMs = now
        speak(message, utteranceId = "msg_$now")
    }

    fun resetDeduplication() {
        lastSpokenKey = ""
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        abandonAudioFocus()
    }

    fun release() {
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
        isReady.set(false)
    }

    private fun speak(text: String, utteranceId: String) {
        requestDuckAudioFocus()
        runCatching {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    private fun requestDuckAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(navAudioAttributes)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                activeFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    companion object {
        fun formatTurnPhrase(
            maneuver: ManeuverType,
            distanceMeters: Double,
            roadName: String,
            useImperialUnits: Boolean,
            bucket: String
        ): String {
            if (maneuver == ManeuverType.ARRIVE) {
                return if (roadName.isNotBlank()) "You have arrived at $roadName." else "You have arrived at your destination."
            }
            val cleanRoad = roadName.trim().takeIf { it.isNotBlank() && !it.equals("GPX Tour", ignoreCase = true) }
            val action = maneuver.shortLabel.lowercase(Locale.US)
            val roadSuffix = if (cleanRoad != null) " onto $cleanRoad" else ""

            if (bucket == "now") {
                return "Now, $action$roadSuffix."
            }
            val distPhrase = if (useImperialUnits) {
                val feet = (distanceMeters * 3.28084).roundToInt()
                if (feet >= 1000) {
                    val tenthsMiles = ((distanceMeters / 1609.34) * 10.0).roundToInt() / 10.0
                    "In $tenthsMiles miles"
                } else {
                    val rounded = ((feet + 25) / 50) * 50
                    "In ${rounded.coerceAtLeast(100)} feet"
                }
            } else {
                val meters = distanceMeters.roundToInt()
                if (meters >= 1000) {
                    val tenthsKm = ((distanceMeters / 1000.0) * 10.0).roundToInt() / 10.0
                    "In $tenthsKm kilometers"
                } else {
                    val rounded = ((meters + 25) / 50) * 50
                    "In ${rounded.coerceAtLeast(50)} meters"
                }
            }
            return "$distPhrase, $action$roadSuffix."
        }
    }
}
