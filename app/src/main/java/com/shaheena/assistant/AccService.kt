package com.shaheena.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AccService : AccessibilityService() {
    companion object {
        @Volatile var inst: AccService? = null
        @Volatile private var sendUntil = 0L
        fun armSend() { sendUntil = System.currentTimeMillis() + 20000 }
    }

    override fun onServiceConnected() { inst = this }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        inst = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (System.currentTimeMillis() > sendUntil) return
        val pkg = e?.packageName?.toString() ?: return
        if (!pkg.startsWith("com.whatsapp")) return
        val root = rootInActiveWindow ?: return
        for (label in listOf("Send", "भेजें", "ارسال")) {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            for (n in nodes) {
                val t = clickable(n)
                if (t != null && t.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    sendUntil = 0L
                    return
                }
            }
        }
    }

    private fun clickable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var x = n
        var i = 0
        while (x != null && i < 6) {
            if (x.isClickable) return x
            x = x.parent
            i++
        }
        return null
    }

    fun clickText(t: String): Boolean {
        val root = rootInActiveWindow ?: return false
        for (n in root.findAccessibilityNodeInfosByText(t)) {
            val c = clickable(n)
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    fun back() { performGlobalAction(GLOBAL_ACTION_BACK) }
    fun home() { performGlobalAction(GLOBAL_ACTION_HOME) }
}
