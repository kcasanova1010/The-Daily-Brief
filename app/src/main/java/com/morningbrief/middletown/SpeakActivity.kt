package com.morningbrief.middletown

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import java.util.Locale

/**
 * Invisible tap-to-speak player for the widget's phrase buttons.
 *
 * A home-screen widget cannot play audio itself, so each speaker button in
 * the large widget launches this translucent activity with the phrase's
 * native text and language. It speaks once via the device's text-to-speech
 * engine, then finishes. No UI is ever shown.
 */
class SpeakActivity : Activity(), TextToSpeech.OnInitListener {

    companion object {
        const val EXTRA_TEXT = "com.morningbrief.middletown.EXTRA_SPEAK_TEXT"
        const val EXTRA_LOCALE = "com.morningbrief.middletown.EXTRA_SPEAK_LOCALE"
        const val EXTRA_LANG_TITLE = "com.morningbrief.middletown.EXTRA_SPEAK_LANG_TITLE"
    }

    private var tts: TextToSpeech? = null
    private var speakText: String = ""
    private var localeTag: String = "en-US"
    private var langTitle: String = ""
    private var finished = false
    private val handler = Handler(Looper.getMainLooper())
    private val safetyFinish = Runnable { finishOnce() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speakText = intent.getStringExtra(EXTRA_TEXT)?.trim().orEmpty()
        localeTag = intent.getStringExtra(EXTRA_LOCALE)?.trim().orEmpty().ifEmpty { "en-US" }
        langTitle = intent.getStringExtra(EXTRA_LANG_TITLE)?.trim().orEmpty()
        if (speakText.isEmpty()) {
            finishOnce()
            return
        }
        // Never leave an invisible activity hanging around.
        handler.postDelayed(safetyFinish, 20_000)
        tts = TextToSpeech(applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (finished) return
        if (status != TextToSpeech.SUCCESS) {
            toast("Text-to-speech isn't available on this phone.")
            finishOnce()
            return
        }
        val engine = tts ?: run {
            finishOnce()
            return
        }
        val locale = Locale.forLanguageTag(localeTag)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val name = langTitle.ifEmpty { locale.displayLanguage }
            toast("No $name voice installed — check Settings → Text-to-speech output.")
            finishOnce()
            return
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                handler.post { finishOnce() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handler.post { finishOnce() }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handler.post { finishOnce() }
            }
        })
        engine.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, "daily_brief_phrase")
    }

    private fun toast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
    }

    private fun finishOnce() {
        if (finished) return
        finished = true
        handler.removeCallbacks(safetyFinish)
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(safetyFinish)
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        super.onDestroy()
    }
}
