package com.shaheena.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class Speaker(ctx: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(ctx.applicationContext, this)
    private var ready = false
    private var pending: (() -> Unit)? = null
    private val h = Handler(Looper.getMainLooper())

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        if (t.setLanguage(Locale("hi", "IN")) < 0) t.setLanguage(Locale.getDefault())
        try {
            val hv = t.voices?.filter { it.locale.language == "hi" } ?: emptyList()
            val f = hv.firstOrNull { it.name.contains("female", true) || it.name.contains("-hia-") || it.name.contains("-hic-") }
                ?: hv.firstOrNull { !it.isNetworkConnectionRequired }
                ?: hv.firstOrNull()
            if (f != null) t.voice = f
        } catch (e: Exception) {
        }
        t.setPitch(1.2f)
        t.setSpeechRate(0.95f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { fire() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { fire() }
        })
        ready = true
    }

    private fun fire() {
        h.post {
            val p = pending
            pending = null
            p?.invoke()
        }
    }

    fun say(text: String, done: (() -> Unit)? = null) {
        val t = tts
        if (t == null || !ready || text.isBlank()) {
            if (done != null) h.post { done() }
            return
        }
        pending = done
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime())
        val mine = done
        if (mine != null) {
            h.postDelayed({
                if (pending === mine) {
                    pending = null
                    mine()
                }
            }, 25000)
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
