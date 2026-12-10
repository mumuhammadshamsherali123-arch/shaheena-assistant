package com.shaheena.assistant

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var speaker: Speaker
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView
    private lateinit var dg: TextView
    private val ph = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            synchronized(Diag.lines) { dg.text = Diag.lines.takeLast(8).joinToString("\n") }
            ph.postDelayed(this, 1000)
        }
    }
    private val mic = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val t = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (t != null) ask(t)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(t: String, bg: String = "#C43D6B", f: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.setTextColor(Color.WHITE)
        b.setBackgroundColor(Color.parseColor(bg))
        b.textSize = 15f
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(8)
        b.layoutParams = lp
        b.setOnClickListener { f() }
        return b
    }

    private fun label(t: String, size: Float = 14f, col: String = "#E8DDF5"): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(Color.parseColor(col))
        v.setPadding(0, dp(10), 0, dp(2))
        return v
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(28), dp(20), dp(28))
        scroll.addView(root)
        setContentView(scroll)

        val img = ImageView(this)
        img.setImageResource(R.drawable.shaheena)
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        root.addView(img, LinearLayout.LayoutParams(dp(170), dp(272)).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        val title = label("शहीना", 28f, "#FFFFFF")
        title.gravity = Gravity.CENTER
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)
        status = label("", 15f, "#F2C94C")
        status.gravity = Gravity.CENTER
        root.addView(status)

        toggle = btn("शहीना को जगाइए (सुनना शुरू)") { toggleService() }
        root.addView(toggle)

        root.addView(label("1. Gemini key (मुफ़्त: aistudio.google.com/apikey)"))
        val keyBox = EditText(this)
        keyBox.hint = "AIza..."
        keyBox.setTextColor(Color.WHITE)
        keyBox.setHintTextColor(Color.GRAY)
        keyBox.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyBox.setText(Core.key(this))
        root.addView(keyBox)
        root.addView(btn("key सेव करें", "#6B4A9A") {
            getSharedPreferences("sh", 0).edit().putString("gkey", keyBox.text.toString().trim()).apply()
            addLog("✔ key सेव हो गई")
        })

        root.addView(label("2. इजाज़तें"))
        root.addView(btn("माइक / संपर्क / कॉल / नोटिफ़िकेशन", "#6B4A9A") {
            val p = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
            ActivityCompat.requestPermissions(this, p.toTypedArray(), 1)
        })
        root.addView(btn("दूसरे ऐप के ऊपर दिखाना (ज़रूरी)", "#6B4A9A") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
        })
        root.addView(btn("Accessibility चालू करें (बटन दबाने के लिए)", "#6B4A9A") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(btn("बैटरी की पाबंदी हटाएँ (बैकग्राउंड के लिए)", "#6B4A9A") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })

        root.addView(label("3. आवाज़ और सुनना जाँचें"))
        root.addView(btn("🎤 बोलकर पूछें (एक बार)", "#2E7D5B") {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "बोलिए...")
            try {
                mic.launch(i)
            } catch (e: Exception) {
                Diag.log("⚠ इस फ़ोन में आवाज़ से लिखने की सुविधा नहीं मिली")
            }
        })
        root.addView(btn("🔊 आवाज़ जाँचें", "#2E7D5B") { speaker.say("नमस्ते, मैं शहीना हूँ। आपकी क्या मदद करूँ?") })
        root.addView(btn("हिंदी आवाज़ डाउनलोड", "#6B4A9A") {
            try {
                startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        })
        root.addView(btn("आवाज़ (TTS) की सेटिंग", "#6B4A9A") {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        })
        dg = label("स्थिति: ...", 13f, "#F2C94C")
        root.addView(dg)
        root.addView(label("4. बात करके देखिए"))
        log = label("कहिए: \"शहीना, यूट्यूब पर अरिजीत सिंह चलाओ\"", 14f, "#CFC3E0")
        root.addView(log)
        val box = EditText(this)
        box.hint = "यहाँ लिखकर भी कह सकते हैं"
        box.setTextColor(Color.WHITE)
        box.setHintTextColor(Color.GRAY)
        box.imeOptions = EditorInfo.IME_ACTION_SEND
        box.setSingleLine(true)
        root.addView(box)
        fun send() {
            val t = box.text.toString().trim()
            if (t.isEmpty()) return
            box.setText("")
            addLog("आप: " + t)
            Core.process(this, t) { r ->
                addLog("शहीना: " + r.say)
                val extra = Actions.execute(this, r)
                speaker.say(if (extra != null) r.say + " " + extra else r.say)
                if (extra != null) addLog("⚠ " + extra)
            }
        }
        box.setOnEditorActionListener { _, _, _ -> send(); true }
        root.addView(btn("भेजें") { send() })
    }

    private fun ask(t: String) {
        addLog("आप: " + t)
        Core.process(this, t) { r ->
            addLog("शहीना: " + r.say)
            val extra = Actions.execute(this, r)
            speaker.say(if (extra != null) r.say + " " + extra else r.say)
            if (extra != null) addLog("⚠ " + extra)
        }
    }

    private fun addLog(t: String) {
        log.text = log.text.toString() + "\n" + t
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toggleService() {
        val i = Intent(this, ListenService::class.java)
        if (ListenService.running) {
            stopService(i)
            ListenService.running = false
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                addLog("पहले माइक की इजाज़त दीजिए (बटन 2)")
                return
            }
            ContextCompat.startForegroundService(this, i)
            ListenService.running = true
        }
        refresh()
    }

    private fun refresh() {
        val on = ListenService.running
        status.text = if (on) "● सुन रही हूँ — \"शहीना\" कहिए" else "○ अभी सो रही हूँ"
        toggle.text = if (on) "शहीना को सुलाइए (बंद)" else "शहीना को जगाइए (सुनना शुरू)"
    }

    override fun onResume() {
        super.onResume()
        refresh()
        ph.post(tick)
    }

    override fun onPause() {
        ph.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }
}
