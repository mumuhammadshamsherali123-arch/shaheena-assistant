package com.shaheena.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import java.net.URLEncoder

object Actions {
    private fun go(ctx: Context, i: Intent): Boolean {
        return try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun findNumber(ctx: Context, who: String): String? {
        val digits = who.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 7) return digits
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val c = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%" + who.trim() + "%"), null
        )
        c?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun intl(n: String): String {
        val d = n.filter { it.isDigit() }
        return if (d.length == 10) "91" + d else d
    }

    private fun openApp(ctx: Context, name: String): Boolean {
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(q, 0)
        val n = name.trim().lowercase()
        if (n.isEmpty()) return false
        val hit = list.firstOrNull { it.loadLabel(pm).toString().lowercase() == n }
            ?: list.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(n) }
            ?: list.firstOrNull { n.contains(it.loadLabel(pm).toString().lowercase()) && it.loadLabel(pm).length > 2 }
        val pkg = hit?.activityInfo?.packageName ?: return false
        val li = pm.getLaunchIntentForPackage(pkg) ?: return false
        return go(ctx, li)
    }

    fun execute(ctx: Context, r: Reply): String? {
        val a = r.a.trim()
        val b = r.b.trim()
        when (r.type) {
            "open_app" -> if (!openApp(ctx, a)) return "मुझे " + a + " नाम का ऐप नहीं मिला।"
            "youtube" -> {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + enc(a)))
                if (ctx.packageManager.getLaunchIntentForPackage("com.google.android.youtube") != null) i.setPackage("com.google.android.youtube")
                go(ctx, i)
            }
            "maps" -> go(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + enc(a))))
            "web" -> go(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + enc(a))))
            "call" -> {
                val n = findNumber(ctx, a) ?: return "मुझे " + a + " का नंबर नहीं मिला। संपर्क की इजाज़त दे दीजिए।"
                val uri = Uri.parse("tel:" + n)
                val can = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                go(ctx, Intent(if (can) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri))
            }
            "sms" -> {
                val n = findNumber(ctx, a) ?: return "मुझे " + a + " का नंबर नहीं मिला।"
                val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + n))
                i.putExtra("sms_body", b)
                go(ctx, i)
            }
            "whatsapp" -> {
                val n = findNumber(ctx, a) ?: return "मुझे " + a + " का नंबर नहीं मिला।"
                AccService.armSend()
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + intl(n) + "?text=" + enc(b)))
                if (!go(ctx, i)) return "व्हाट्सऐप नहीं खुल पाया।"
                if (AccService.inst == null) return "मैसेज लिख दिया है, भेजने के लिए Accessibility चालू कर दीजिए, तब मैं खुद भेज दूँगी।"
            }
            "settings" -> {
                val act = when (a.lowercase()) {
                    "wifi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS
                    "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                    "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                    "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                    "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                    "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
                    "data" -> Settings.ACTION_WIRELESS_SETTINGS
                    else -> Settings.ACTION_SETTINGS
                }
                go(ctx, Intent(act))
            }
            "back" -> { val s = AccService.inst ?: return "Accessibility चालू कीजिए।"; s.back() }
            "home" -> { val s = AccService.inst ?: return "Accessibility चालू कीजिए।"; s.home() }
            "click" -> { val s = AccService.inst ?: return "Accessibility चालू कीजिए।"; if (!s.clickText(a)) return "स्क्रीन पर " + a + " नहीं दिखा।" }
        }
        return null
    }
}
