package com.silvershireinn.app.utils

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText

/**
 * Typed faces become emoji: ":)" -> 🙂, "<3" -> ❤️ and so on, like other messengers.
 *
 *  - Only at the start of the text or after a space (so links like "https://" and words stay as typed).
 *  - Faces ending in a symbol (":)", ":/", "<3") change as soon as they are typed; ones ending in
 *    a letter (":D", ":P", "xD") change at the next space, or when the message is sent, so
 *    typing ":Doctor" doesn't change halfway.
 *  - Backspace right after a change puts the typed face back (and it stays that way).
 *  - Off in Settings > Chats when not wanted.
 */
object Emoticons {
    // Longest first, so ":-)" wins over ":)" and "</3" over "<3"
    private val MAP: List<Pair<String, String>> = listOf(
        ">:(" to "😠", ":'(" to "😢", ":')" to "🥲",
        ":-)" to "🙂", ":-(" to "🙁", ":-D" to "😄", ";-)" to "😉",
        ":-P" to "😛", ":-p" to "😛", ":-/" to "😕", ":-|" to "😐",
        ":-O" to "😮", ":-o" to "😮", ":-*" to "😘", "B-)" to "😎",
        "</3" to "💔", "^_^" to "😊", "-_-" to "😑", "o_O" to "😳", "O_o" to "😳",
        ":)" to "🙂", ":(" to "🙁", ":D" to "😄", ";)" to "😉",
        ":P" to "😛", ":p" to "😛", ";P" to "😜", ";p" to "😜",
        ":/" to "😕", ":\\" to "😕", ":|" to "😐",
        ":O" to "😮", ":o" to "😮", ":*" to "😘",
        "xD" to "😆", "XD" to "😆", "<3" to "❤️"
    )

    private fun wordy(t: String) = t.last().isLetterOrDigit()

    /** Where a face ends at [end] in [s] (start index) if it may change there, else null. */
    private fun match(s: CharSequence, end: Int, wantWordy: Boolean): Pair<Int, Pair<String, String>>? {
        for (p in MAP) {
            val t = p.first
            if (wordy(t) != wantWordy) continue
            val st = end - t.length
            if (st < 0) continue
            if (!s.regionMatchesText(st, t)) continue
            if (st > 0 && !s[st - 1].isWhitespace()) continue
            return st to p
        }
        return null
    }

    private fun CharSequence.regionMatchesText(at: Int, t: String): Boolean {
        if (at + t.length > length) return false
        for (i in t.indices) if (this[at + i] != t[i]) return false
        return true
    }

    /** At send: a face at the very end that was waiting for a space ("ok :D"). */
    fun convertTail(text: String): String {
        if (!PreferenceManager.emoticonsToEmoji) return text
        val m = match(text, text.length, true) ?: return text
        return text.substring(0, m.first) + m.second.second
    }

    private val attached = java.util.WeakHashMap<EditText, Boolean>()

    /** Watches a typing box (once per box). */
    fun attach(et: EditText) {
        if (attached.put(et, true) != null) return
        et.addTextChangedListener(object : TextWatcher {
            private var busy = false
            private var eStart = 0; private var eBefore = 0; private var eCount = 0
            private var undoAt = -1; private var undoEmoji = ""; private var undoFace = ""
            private var keepAt = -1        // a face put back by backspace: left alone

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (busy) return
                eStart = start; eBefore = before; eCount = count
            }

            override fun afterTextChanged(s: Editable?) {
                if (busy || s == null || !PreferenceManager.emoticonsToEmoji) return
                if (s.isEmpty()) { undoAt = -1; keepAt = -1; return }     // sent / cleared
                // Backspace right after a change: the face comes back as typed
                if (undoAt >= 0) {
                    val at = undoAt; val emoji = undoEmoji; val face = undoFace
                    undoAt = -1
                    if (eCount == 0 && eBefore > 0 && eStart == at && eStart + eBefore <= at + emoji.length &&
                        !s.regionMatchesText(at, emoji)) {
                        busy = true
                        try {
                            // whatever is left of the emoji (half of a pair) goes too
                            var leftover = 0
                            while (at + leftover < s.length && leftover < emoji.length - eBefore &&
                                s[at + leftover] == emoji[eBefore + leftover]) leftover++
                            if (leftover > 0) s.delete(at, at + leftover)
                            s.insert(at, face)
                            et.setSelection((at + face.length).coerceAtMost(s.length))
                        } catch (_: Exception) {} finally { busy = false }
                        keepAt = at
                        return
                    }
                }
                if (eCount != 1 || eBefore != 0) return        // typing one character at a time only
                val end = eStart + 1
                if (end > s.length) return
                val typed = s[eStart]
                val m = if (typed.isWhitespace()) match(s, eStart, true) else match(s, end, false)
                val blocked = m != null && m.first == keepAt
                if (typed.isWhitespace()) keepAt = -1
                if (m == null || blocked) return
                val (st, pair) = m
                val faceEnd = st + pair.first.length
                busy = true
                try {
                    s.replace(st, faceEnd, pair.second)
                    undoAt = st; undoEmoji = pair.second; undoFace = pair.first
                    if (keepAt > st) keepAt += pair.second.length - pair.first.length
                } catch (_: Exception) {} finally { busy = false }
            }
        })
    }
}
