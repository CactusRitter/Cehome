package com.cehome.app.home

import com.ce.kit.log.AppLog

/**
 * What the house said, for Settings → Diagnostics: each thing is written only when it changes, so the readings every few
 * seconds do not fill the log.
 */
class HouseLog(private val write: (tag: String, text: String) -> Unit = AppLog::i) {
    private val last = HashMap<String, String>()

    /** Writes [text] if it is not what was last said of [key]. */
    fun note(tag: String, key: String, text: String) {
        synchronized(last) { if (last.put("$tag/$key", text) == text) return }
        write(tag, if (key.isEmpty()) text else "$key: $text")
    }

    companion object {
        val shared = HouseLog()
    }
}
