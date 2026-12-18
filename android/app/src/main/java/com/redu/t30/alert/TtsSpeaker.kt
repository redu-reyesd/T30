package com.redu.t30.alert

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.ArrayDeque
import java.util.Locale

/**
 * Android TextToSpeech wrapper implementing [Speaker].
 *
 * The engine initializes asynchronously, so alerts requested before it is
 * ready are queued (capped) and flushed once initialization completes.
 * Speech uses the ALARM audio stream so warnings cut through cabin noise.
 */
class TtsSpeaker(context: Context) : Speaker {

    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayDeque<String>()

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.apply {
                    setAudioAttributes(attrs)
                    val locale = Locale.getDefault()
                    language = if (isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                        locale
                    } else {
                        Locale.US // fallback so alerts still speak
                    }
                    setSpeechRate(1.0f)
                }
                ready = true
                while (pending.isNotEmpty()) speakNow(pending.removeFirst())
            }
        }
    }

    override fun speak(text: String) {
        if (ready) {
            speakNow(text)
        } else {
            if (pending.size >= MAX_PENDING) pending.removeFirst()
            pending.addLast(text)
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
        private const val UTTERANCE_ID = "t30-alert"
        private const val MAX_PENDING = 5
    }
}