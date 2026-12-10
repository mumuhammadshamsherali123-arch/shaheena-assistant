package com.shaheena.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.ServiceCompat

class ListenService : Service() {
    companion object {
        @Volatile var running = false
        const val CH = "sh_listen"
        val WAKE = listOf("शहीना", "शाहीना", "शहिना", "शाहिना", "शेहीना", "शहीन", "shaheena", "shahina", "shaheen", "shahin", "shehina", "sheena", "शीना", "शहनी", "شہینہ", "شاہینہ")
    }

    private var speaker: Speaker? = null
    private var rec: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())
    private var cmdMode = false
    private var busy = false
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Shaheena", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH)
            .setContentTitle("शहीना सुन रही है")
            .setContentText("\"शहीना\" बोलकर बुलाइए")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        speaker = Speaker(this)
        h.postDelayed({ startListening() }, 1500)
        Diag.log("● सुनना शुरू")
    }

    private fun speechIntent(): Intent {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        return i
    }

    private fun restartSoon(ms: Long) {
        if (stopped) return
        h.postDelayed({ startListening() }, ms)
    }

    private fun startListening() {
        if (stopped || busy) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Diag.log("⚠ माइक की इजाज़त नहीं है")
            stopSelf()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Diag.log("⚠ इस फ़ोन में आवाज़ पहचानने वाली सुविधा (Google) नहीं मिली, इसलिए \"शहीना\" सुनना बंद। ऊपर वाला बोलकर पूछें बटन आज़माएँ")
            stopSelf()
            return
        }
        try { rec?.destroy() } catch (e: Exception) {}
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onError(error: Int) {
                if (error != 7 && error != 6) Diag.log("सुनने में त्रुटि " + error)
                cmdMode = false
                restartSoon(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2000 else 500)
            }
            override fun onResults(results: Bundle?) {
                val l = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                handle(l)
            }
        })
        r.startListening(speechIntent())
    }

    private fun handle(list: List<String>) {
        val text = list.firstOrNull() ?: ""
        if (text.isNotBlank()) Diag.log("सुना: " + text)
        if (cmdMode) {
            cmdMode = false
            if (text.isBlank()) { restartSoon(300); return }
            process(text)
            return
        }
        for (cand in list) {
            val low = cand.lowercase()
            for (w in WAKE) {
                val idx = low.indexOf(w)
                if (idx >= 0) {
                    val rest = cand.substring(idx + w.length).trim().trim(',', '।', '.')
                    if (rest.length > 2) {
                        process(rest)
                    } else {
                        busy = true
                        speaker?.say("जी?") {
                            busy = false
                            cmdMode = true
                            startListening()
                        }
                    }
                    return
                }
            }
        }
        restartSoon(100)
    }

    private fun process(text: String) {
        busy = true
        Core.process(this, text) { r ->
            val extra = Actions.execute(this, r)
            val say = if (extra != null) r.say + " " + extra else r.say
            Diag.log("शहीना: " + say)
            speaker?.say(say) {
                busy = false
                restartSoon(300)
            } ?: run { busy = false; restartSoon(300) }
        }
    }

    override fun onDestroy() {
        stopped = true
        running = false
        h.removeCallbacksAndMessages(null)
        try { rec?.destroy() } catch (e: Exception) {}
        speaker?.shutdown()
        super.onDestroy()
    }
}
