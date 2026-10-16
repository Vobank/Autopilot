package com.vova.autopilot

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Простой помощник озвучки: лениво поднимает TTS и проговаривает текст. */
object Tts {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = ArrayList<String>()

    private fun ensure(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                try {
                    tts?.language = Locale("ru")
                } catch (_: Exception) {
                }
                synchronized(queue) {
                    queue.forEach { tts?.speak(it, TextToSpeech.QUEUE_ADD, null, it.hashCode().toString()) }
                    queue.clear()
                }
            }
        }
    }

    fun speak(context: Context, text: String) {
        if (text.isBlank()) return
        ensure(context)
        if (ready) {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
        } else {
            synchronized(queue) { queue.add(text) }
        }
        RuleStore.log(context, "Озвучка: $text")
    }
}
