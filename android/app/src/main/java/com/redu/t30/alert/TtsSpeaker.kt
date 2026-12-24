package com.redu.t30.alert

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.ArrayDeque
import java.util.Locale

/**
 * Android TextToSpeech wrapper implementing [Speaker].
 *
 * The engine initializes asynchronously, so alerts requested before it is
 * ready are queued (capped) and flushed once initialization completes.
 * Speech uses the ALARM audio stream so warnings cut through cabin noise.
 *
 * M4.3: [isReady]/[failReason] expose engine state so the settings screen can
 * surface problems (no engine, no voice data) instead of failing silently.
 */
class TtsSpeaker(context: Context) : Speaker {

    private var tts: TextToSpeech? = null
    private var ready = false

    /** Human-readable reason when the engine can't speak; null while fine. */
    var failReason: String? = null
        private set

    val isReady: Boolean get() = ready

    private val pending = ArrayDeque<String>()

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                t.setAudioAttributes(attrs)
                val locale = pickLanguage(t)
                if (locale != null) {
                    t.language = locale
                    t.setSpeechRate(1.0f)
                    ready = true
                    Log.i(TAG, "init OK, language=$locale")
                    while (pending.isNotEmpty()) speakNow(pending.removeFirst())
                } else {
                    Log.w(TAG, "init OK but no usable voice data: $failReason")
                }
            } else {
                failReason = "engine init failed (status $status)"
                Log.w(TAG, failReason!!)
            }
        }
    }

    /** Device language if fully available, else US; null when neither has voice data. */
    private fun pickLanguage(t: TextToSpeech): Locale? {
        val device = Locale.getDefault()
        if (t.isLanguageAvailable(device) >= TextToSpeech.LANG_AVAILABLE) return device
        if (t.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE) return Locale.US
        failReason = "no voice data for '${device.language}' or en-US"
        return null
    }

    override fun speak(text: String) {
        if (ready) {
            Log.d(TAG, "speak: $text")
            speakNow(text)
        } else {
            if (pending.size >= MAX_PENDING) pending.removeFirst()
            pending.addLast(text)
            Log.d(TAG, "queued (engine ${failReason ?: "initializing"}): $text")
        }
    }

    private fun speakNow(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    fun shutdown() {
        pending.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    companion object {
        private const val TAG = "T30TTS"
        private const val UTTERANCE_ID = "t30-alert"
        private const val MAX_PENDING = 5
    }
}