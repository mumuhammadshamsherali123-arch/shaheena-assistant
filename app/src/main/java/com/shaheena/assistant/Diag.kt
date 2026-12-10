package com.shaheena.assistant

object Diag {
    val lines = ArrayList<String>()

    fun log(s: String) {
        synchronized(lines) {
            lines.add(s)
            while (lines.size > 40) lines.removeAt(0)
        }
    }
}
