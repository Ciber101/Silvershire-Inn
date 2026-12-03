package com.silvershireinn.app.ui.chat

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.silvershireinn.app.SilvershireApp
import com.silvershireinn.app.R
import com.silvershireinn.app.crypto.CryptoManager
import com.silvershireinn.app.model.Message
import com.silvershireinn.app.network.WebSocketManager
import com.silvershireinn.app.utils.PreferenceManager
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Emoji reactions on messages. Each person has at most one per message. The emoji travels
 * end-to-end encrypted like a message ({"type":"react", "payload": <encrypted emoji>}); the
 * server keeps them on the message so every device (and the web app) sees them. On the phone
 * they are stored decrypted in Message.reactions as {"username": "emoji"}.
 */
object Reactions {
    val QUICK = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

    private val cache = android.util.LruCache<String, String>(512)     // encrypted payload -> emoji
    private val me get() = PreferenceManager.username

    fun parse(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val o = JSONObject(json)
            val out = LinkedHashMap<String, String>()
            for (k in o.keys()) { val v = o.optString(k); if (v.isNotBlank()) out[k] = v }
            out
        } catch (_: Exception) { emptyMap() }
    }

    private fun encode(map: Map<String, String>): String? = if (map.isEmpty()) null else JSONObject(map as Map<*, *>).toString()

    fun mine(msg: Message): String? = parse(msg.reactions)[me]

    private fun decryptOne(user: String, payload: String): String? {
        val key = "${payload.length}:${payload.hashCode()}:${payload.takeLast(32)}"
        cache.get(key)?.let { return it }
        val e = try { CryptoManager.decryptIfE2E(payload, preferSelf = user == me) } catch (_: Throwable) { null } ?: return null
        val clean = e.trim().take(24)
        if (clean.isEmpty() || clean.startsWith("🔒")) return null      // couldn't be read
        cache.put(key, clean)
        return clean
    }

    /** The server's encrypted {user: payload} for a message (from history) onto the stored one. */
    suspend fun applyFromServer(messageId: String, enc: JSONObject?) {
        val dao = SilvershireApp.database.messageDao()
        val map = LinkedHashMap<String, String>()
        if (enc != null) for (u in enc.keys()) {
            val p = enc.optString(u)
            if (p.isNotBlank()) decryptOne(u, p)?.let { map[u] = it }
        }
        val json = encode(map)
        if (dao.getReactions(messageId) != json) dao.setReactions(messageId, json)
    }

    /** One person reacted (or took theirs back: [payload] null). */
    suspend fun applyEvent(messageId: String, from: String, payload: String?) {
        val dao = SilvershireApp.database.messageDao()
        val cur = parse(dao.getReactions(messageId)).toMutableMap()
        if (payload.isNullOrBlank()) cur.remove(from)
        else cur[from] = decryptOne(from, payload) ?: return
        val json = encode(cur)
        if (dao.getReactions(messageId) != json) dao.setReactions(messageId, json)
    }

    /** React to [msg] with [emoji] (null, or the same one again, takes it back). */
    fun send(msg: Message, emoji: String?, onError: ((String) -> Unit)? = null) {
        val mineNow = mine(msg)
        val e = if (emoji != null && emoji == mineNow) null else emoji
        val groupId = msg.groupId
        val to = groupId ?: msg.conversationId
        if (to.isBlank()) return
        SilvershireApp.appScope.launch {
            val dao = SilvershireApp.database.messageDao()
            val before = dao.getReactions(msg.messageId)
            val cur = parse(before).toMutableMap()
            if (e == null) cur.remove(me) else cur[me] = e
            dao.setReactions(msg.messageId, encode(cur))           // shows at once
            if (e != null) EmojiRecents.remember(SilvershireApp.instance, e)
            val payload: Any = if (e == null) JSONObject.NULL else try {
                if (groupId != null) ChatSender.encryptForGroup(groupId, e) else ChatSender.encryptFor(to, e)
            } catch (_: Exception) {
                dao.setReactions(msg.messageId, before)
                onError?.invoke("Couldn't react: no encryption key yet")
                return@launch
            }
            val j = JSONObject().put("type", "react").put("to", to).put("messageId", msg.messageId).put("payload", payload)
            if (!ChatSender.sendWithRetry { WebSocketManager.sendRaw(j.toString()) }) {
                dao.setReactions(msg.messageId, before)
                onError?.invoke("Couldn't react: not connected")
            }
        }
    }

    // ── UI ───────────────────────────────────────────────────────────────────

    /** "👍 ❤️ 2" for a message's reactions ("" when none). */
    fun summary(json: String?): String {
        val m = parse(json)
        if (m.isEmpty()) return ""
        val counts = LinkedHashMap<String, Int>()
        for (e in m.values) counts[e] = (counts[e] ?: 0) + 1
        return counts.entries.joinToString("  ") { (e, n) -> if (n > 1) "$e $n" else e }
    }

    /**
     * The little pill under a bubble's bottom corner. Added to the message row once; the bubble
     * gets room below it so the pill overlaps its edge.
     */
    fun bindPill(row: ViewGroup, bubble: View, msg: Message, mine: Boolean, onTap: (Message) -> Unit) {
        val frame = row as? FrameLayout ?: return
        val ctx = row.context
        val d = ctx.resources.displayMetrics.density
        var pill = row.findViewWithTag<TextView?>("reactions")
        val text = if (msg.isDeleted) "" else summary(msg.reactions)
        val blp = bubble.layoutParams as? FrameLayout.LayoutParams ?: return
        if (text.isEmpty()) {
            pill?.visibility = View.GONE
            if (blp.bottomMargin != 0) { blp.bottomMargin = 0; bubble.layoutParams = blp }
            return
        }
        if (pill == null) {
            pill = TextView(ctx).apply {
                tag = "reactions"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.color_text_primary))
                setPadding((8 * d).toInt(), 0, (8 * d).toInt(), 0)
                minWidth = (30 * d).toInt()
                elevation = 3 * d
                background = GradientDrawable().apply {
                    cornerRadius = 13 * d
                    setColor(ContextCompat.getColor(ctx, R.color.color_surface))
                    setStroke(maxOf(1, (1 * d).toInt()), ContextCompat.getColor(ctx, R.color.color_divider))
                }
            }
            frame.addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (26 * d).toInt()))
        }
        pill.text = text
        pill.visibility = View.VISIBLE
        pill.contentDescription = "Reactions: $text"
        pill.setOnClickListener { onTap(msg) }
        val want = (18 * d).toInt()
        if (blp.bottomMargin != want) { blp.bottomMargin = want; bubble.layoutParams = blp }
        val plp = pill.layoutParams as FrameLayout.LayoutParams
        val g = Gravity.BOTTOM or (if (mine) Gravity.END else Gravity.START)
        val side = (if (mine) blp.marginEnd else blp.marginStart) + (14 * d).toInt()
        if (plp.gravity != g || (if (mine) plp.marginEnd else plp.marginStart) != side) {
            plp.gravity = g
            if (mine) { plp.marginEnd = side; plp.marginStart = 0 } else { plp.marginStart = side; plp.marginEnd = 0 }
            pill.layoutParams = plp
        }
        pill.bringToFront()
    }

    /**
     * Row of quick reactions for the top of a long-press menu: tap one to react (tap yours again
     * to take it back); "+" opens every emoji.
     */
    fun quickRow(ctx: Context, current: String?, onPick: (String?) -> Unit, onMore: () -> Unit): View {
        val d = ctx.resources.displayMetrics.density
        val gold = ContextCompat.getColor(ctx, R.color.color_gold)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())
        }
        fun cell(label: String, desc: String, on: Boolean, click: () -> Unit) = TextView(ctx).apply {
            text = label
            contentDescription = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            if (on) background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((gold and 0x00FFFFFF) or 0x44000000) }
            setOnClickListener { click() }
        }
        val size = (44 * d).toInt()
        for (e in QUICK) row.addView(cell(e, "React $e", e == current) { onPick(if (e == current) null else e) },
            LinearLayout.LayoutParams(size, size).apply { marginEnd = (2 * d).toInt() })
        if (current != null && current !in QUICK)
            row.addView(cell(current, "Your reaction, tap to remove", true) { onPick(null) }, LinearLayout.LayoutParams(size, size))
        row.addView(cell("+", "More emoji", false) { onMore() }.apply {
            setTextColor(gold); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        }, LinearLayout.LayoutParams(size, size))
        return android.widget.HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    /** Every emoji in a panel, to react with one ([overlay]: shown over other apps). */
    fun showFullPicker(ctx: Context, overlay: Boolean, onPick: (String) -> Unit) {
        val d = ctx.resources.displayMetrics.density
        val panel = EmojiPanel(ctx, showBackspace = false)
        val box = FrameLayout(ctx)
        box.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (340 * d).toInt()))
        val dlg = android.app.AlertDialog.Builder(ctx).setView(box).create()
        panel.onBack = { dlg.dismiss() }
        panel.onPick = { e -> dlg.dismiss(); onPick(e) }
        try {
            if (overlay) dlg.window?.setType(android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            dlg.show()
            dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (360 * d).toInt())
        } catch (_: Exception) {}
    }

    /** Who reacted with what ("You 👍", "Sam ❤️"). */
    fun whoText(msg: Message): String =
        parse(msg.reactions).entries.joinToString("\n") { (u, e) ->
            (if (u == me) "You" else PreferenceManager.displayNameFor(u)) + "  " + e
        }
}
