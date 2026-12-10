package com.shaheena.assistant

import android.Manifest
import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var speaker: Speaker
    private lateinit var ring: FrameLayout
    private lateinit var cap: TextView
    private lateinit var sw: Switch
    private var pulse: ObjectAnimator? = null
    private val ph = Handler(Looper.getMainLooper())
    private val gold = Color.parseColor("#F2C94C")

    private val tick = object : Runnable {
        override fun run() {
            val on = ListenService.running
            if (sw.isChecked != on) {
                sw.setOnCheckedChangeListener(null)
                sw.isChecked = on
                sw.setOnCheckedChangeListener { _, c -> setHandsFree(c) }
            }
            setPulse(on)
            val last = synchronized(Diag.lines) { Diag.lines.lastOrNull() }
            if (last != null && cap.text.toString() != last) cap.text = last
            ph.postDelayed(this, 700)
        }
    }

    private val mic = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val t = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (t != null) ask(t)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun setPulse(on: Boolean) {
        if (on && pulse == null) {
            val a = ObjectAnimator.ofFloat(ring, "alpha", 1f, 0.5f)
            a.duration = 900
            a.repeatCount = ObjectAnimator.INFINITE
            a.repeatMode = ObjectAnimator.REVERSE
            a.interpolator = LinearInterpolator()
            a.start()
            pulse = a
        } else if (!on && pulse != null) {
            pulse?.cancel()
            pulse = null
            ring.alpha = 1f
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#0E2A20"))
        setContentView(root)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(20), dp(20), dp(20), dp(20))
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        val top = View(this)
        col.addView(top, LinearLayout.LayoutParams(1, 0, 1f))

        // golden ring with the picture inside
        ring = FrameLayout(this)
        val rb = GradientDrawable()
        rb.shape = GradientDrawable.OVAL
        rb.setColor(Color.TRANSPARENT)
        rb.setStroke(dp(5), gold)
        ring.background = rb
        ring.setPadding(dp(8), dp(8), dp(8), dp(8))
        val img = ImageView(this)
        val bm = BitmapFactory.decodeResource(resources, R.drawable.shaheena)
        val side = bm.width
        val y0 = (bm.height * 0.035f).toInt().coerceAtMost(bm.height - side)
        val crop: Bitmap = Bitmap.createBitmap(bm, 0, y0, side, side)
        img.setImageBitmap(crop)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.clipToOutline = true
        img.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        ring.addView(img, FrameLayout.LayoutParams(-1, -1))
        ring.setOnClickListener { setHandsFree(!ListenService.running) }
        col.addView(ring, LinearLayout.LayoutParams(dp(270), dp(270)))

        sw = Switch(this)
        sw.text = "हैंड्स-फ़्री  "
        sw.setTextColor(Color.WHITE)
        sw.textSize = 17f
        sw.setOnCheckedChangeListener { _, c -> setHandsFree(c) }
        val slp = LinearLayout.LayoutParams(-2, -2)
        slp.topMargin = dp(22)
        col.addView(sw, slp)

        cap = TextView(this)
        cap.setTextColor(Color.parseColor("#CFE8DC"))
        cap.textSize = 13f
        cap.gravity = Gravity.CENTER
        cap.maxLines = 3
        val clp = LinearLayout.LayoutParams(-1, -2)
        clp.topMargin = dp(10)
        col.addView(cap, clp)

        val bottom = View(this)
        col.addView(bottom, LinearLayout.LayoutParams(1, 0, 1f))

        // search bar
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val sb = GradientDrawable()
        sb.cornerRadius = dp(28).toFloat()
        sb.setColor(Color.parseColor("#163D2E"))
        sb.setStroke(dp(1), gold)
        row.background = sb
        row.setPadding(dp(18), dp(2), dp(6), dp(2))
        val box = EditText(this)
        box.hint = "यहाँ लिखें या पूछें..."
        box.setTextColor(Color.WHITE)
        box.setHintTextColor(Color.parseColor("#8FB5A4"))
        box.background = null
        box.setSingleLine(true)
        box.inputType = InputType.TYPE_CLASS_TEXT
        box.imeOptions = EditorInfo.IME_ACTION_SEND
        row.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun send() {
            val t = box.text.toString().trim()
            if (t.isNotEmpty()) {
                box.setText("")
                ask(t)
            }
        }
        box.setOnEditorActionListener { _, _, _ -> send(); true }
        val mb = Button(this)
        mb.text = "🎤"
        mb.textSize = 20f
        mb.background = null
        mb.setOnClickListener {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "बोलिए...")
            try {
                mic.launch(i)
            } catch (e: Exception) {
                Diag.log("⚠ इस फ़ोन में आवाज़ से लिखने की सुविधा नहीं मिली")
            }
        }
        row.addView(mb, LinearLayout.LayoutParams(dp(48), dp(48)))
        col.addView(row, LinearLayout.LayoutParams(-1, dp(56)))

        // tiny settings gear
        val gear = TextView(this)
        gear.text = "⚙"
        gear.textSize = 22f
        gear.setTextColor(Color.parseColor("#8FB5A4"))
        gear.setPadding(dp(14), dp(10), dp(14), dp(10))
        gear.setOnClickListener { settingsMenu() }
        val glp = FrameLayout.LayoutParams(-2, -2)
        glp.gravity = Gravity.TOP or Gravity.END
        glp.topMargin = dp(24)
        root.addView(gear, glp)

        if (Build.VERSION.SDK_INT >= 33 || true) askPermissions()
    }

    private fun askPermissions() {
        val p = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        val need = p.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) ActivityCompat.requestPermissions(this, need.toTypedArray(), 1)
    }

    private fun setHandsFree(on: Boolean) {
        val i = Intent(this, ListenService::class.java)
        if (on) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Diag.log("पहले माइक की इजाज़त दीजिए")
                askPermissions()
                return
            }
            if (!ListenService.running) {
                ContextCompat.startForegroundService(this, i)
                ListenService.running = true
            }
        } else {
            stopService(i)
            ListenService.running = false
        }
    }

    private fun once(key: String): Boolean {
        val p = getSharedPreferences("sh", 0)
        if (p.getBoolean(key, false)) return false
        p.edit().putBoolean(key, true).apply()
        return true
    }

    private fun setupNext() {
        if (!ListenService.running) return
        try {
            if (!Settings.canDrawOverlays(this) && once("ov")) {
                Diag.log("'दूसरे ऐप के ऊपर दिखाना' चालू कीजिए, ताकि मैं बैकग्राउंड से ऐप खोल सकूँ")
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                return
            }
            val pm = getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(packageName) && once("bat")) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
            }
        } catch (e: Exception) {
        }
    }

    private fun settingsMenu() {
        val items = arrayOf(
            "Accessibility चालू करें (बटन दबाने के लिए)",
            "बैटरी की पाबंदी हटाएँ",
            "'दूसरे ऐप के ऊपर दिखाना' चालू करें",
            "इजाज़तें दोबारा माँगें",
            "आवाज़ जाँचें",
            "हिंदी आवाज़ डाउनलोड",
            "आवाज़ (TTS) की सेटिंग",
            "Gemini key बदलें"
        )
        AlertDialog.Builder(this).setItems(items) { _, w ->
            try {
                when (w) {
                    0 -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    1 -> startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
                    2 -> startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                    3 -> askPermissions()
                    4 -> speaker.say("नमस्ते, मैं शहीना हूँ। आपकी क्या मदद करूँ?")
                    5 -> startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    6 -> startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                    7 -> keyDialog()
                }
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }.show()
    }

    private fun keyDialog() {
        val e = EditText(this)
        e.hint = "AIza... या AQ...."
        e.setSingleLine(true)
        AlertDialog.Builder(this).setTitle("Gemini key").setView(e)
            .setPositiveButton("सेव") { _, _ ->
                getSharedPreferences("sh", 0).edit().putString("gkey", e.text.toString().trim()).apply()
                Diag.log("✔ key सेव हो गई")
            }.setNegativeButton("रद्द", null).show()
    }

    private fun ask(t: String) {
        Diag.log("आप: " + t)
        Core.process(this, t) { r ->
            val extra = Actions.execute(this, r)
            val say = if (extra != null) r.say + " " + extra else r.say
            Diag.log("शहीना: " + say)
            speaker.say(say)
        }
    }

    override fun onResume() {
        super.onResume()
        ph.post(tick)
        ph.postDelayed({ setupNext() }, 600)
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
