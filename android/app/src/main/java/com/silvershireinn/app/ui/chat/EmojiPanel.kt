package com.silvershireinn.app.ui.chat

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.silvershireinn.app.R
import com.silvershireinn.app.util.HapticUtil

/** Recently used emoji (shared by the chat, the floating chat and reactions). */
object EmojiRecents {
    private const val PREF = "emoji_prefs"; private const val KEY = "recent"; private const val MAX = 32
    private val drawableCache = HashMap<String, Boolean>()
    private val probe = android.graphics.Paint()

    fun load(c: Context): List<String> =
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "")
            .orEmpty().split('\u0001').filter { it.isNotBlank() }

    fun remember(c: Context, e: String) {
        val list = (listOf(e) + load(c).filter { it != e }).take(MAX)
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, list.joinToString("\u0001")).apply()
    }

    /** Hide emoji this phone can't draw (older Android shows them as empty boxes). */
    fun drawable(list: List<String>): List<String> {
        if (android.os.Build.VERSION.SDK_INT < 23) return list
        return list.filter { e -> drawableCache.getOrPut(e) { try { probe.hasGlyph(e) } catch (_: Throwable) { true } } }
    }

    /** Typed into [et] where the cursor is (replacing a selection). */
    fun insert(et: EditText, e: String) {
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(start)
        et.text?.replace(start, end, e, 0, e.length)
    }

    /** One backspace in [et] (whole emoji, not half of one). */
    fun backspace(et: EditText) {
        et.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        et.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
    }
}

/**
 * Emoji panel that sits in the screen like a keyboard: a back button, one tab per category
 * (recent first), a backspace key and the grid. Used by the chat, the floating chat and the
 * reaction picker; stays open so several can be picked.
 */
class EmojiPanel(ctx: Context, private val showBackspace: Boolean = true) : LinearLayout(ctx) {
    var onPick: ((String) -> Unit)? = null
    var onBackspace: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null

    private val dp = resources.displayMetrics.density
    private val gold = ContextCompat.getColor(ctx, R.color.color_gold)
    private val tabRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val tabScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
    private val grid = RecyclerView(ctx)
    private val glm = GridLayoutManager(ctx, 8)
    private var cats: List<EmojiData.Category> = emptyList()
    private var selected = 0

    init {
        orientation = VERTICAL
        setBackgroundColor(ContextCompat.getColor(ctx, R.color.color_surface))
        isClickable = true          // taps on empty space don't reach the chat behind
        val header = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(iconButton(R.drawable.ic_back, "Back") { onBack?.invoke() })
        tabScroll.addView(tabRow)
        header.addView(tabScroll, LayoutParams(0, (44 * dp).toInt(), 1f))
        if (showBackspace) header.addView(iconButton(R.drawable.ic_backspace, "Backspace") { onBackspace?.invoke() })
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, (46 * dp).toInt()))
        addView(View(ctx).apply { setBackgroundColor(ContextCompat.getColor(ctx, R.color.color_divider)) },
            LayoutParams(LayoutParams.MATCH_PARENT, maxOf(1, dp.toInt())))
        grid.layoutManager = glm
        grid.setPadding((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt())
        grid.clipToPadding = false
        grid.overScrollMode = View.OVER_SCROLL_NEVER
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        reload()
    }

    private fun iconButton(res: Int, label: String, onClick: () -> Unit) = ImageButton(context).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(gold)
        val tv = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
        if (tv.resourceId != 0) setBackgroundResource(tv.resourceId) else background = null
        contentDescription = label
        layoutParams = LayoutParams((46 * dp).toInt(), (44 * dp).toInt())
        setOnClickListener { HapticUtil.vibrate(context); onClick() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val span = (w / (46 * dp)).toInt().coerceIn(6, 12)
        if (span != glm.spanCount) post { glm.spanCount = span }
    }

    /** Rebuilds the tabs (the recent tab changes as emoji are used). */
    fun reload() {
        val recents = EmojiRecents.load(context)
        cats = (if (recents.isNotEmpty()) listOf(EmojiData.Category("Recent", "🕘", recents)) else emptyList()) +
            EmojiData.CATEGORIES
        tabRow.removeAllViews()
        cats.forEachIndexed { i, c ->
            tabRow.addView(TextView(context).apply {
                text = c.icon
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
                contentDescription = c.label
                setOnClickListener { show(i) }
            }, LayoutParams((44 * dp).toInt(), (40 * dp).toInt()))
        }
        show(0)
    }

    private fun show(i: Int) {
        selected = i.coerceIn(0, cats.size - 1)
        for (k in 0 until tabRow.childCount) {
            val t = tabRow.getChildAt(k)
            val on = k == selected
            t.alpha = if (on) 1f else 0.55f
            t.background = if (on) GradientDrawable().apply { cornerRadius = 10 * dp; setColor((gold and 0x00FFFFFF) or 0x33000000) } else null
        }
        grid.adapter = Cells(EmojiRecents.drawable(cats[selected].emojis))
        grid.scrollToPosition(0)
    }

    private inner class Cells(private val list: List<String>) : RecyclerView.Adapter<Cells.VH>() {
        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                gravity = Gravity.CENTER
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * dp).toInt())
            }
            val vh = VH(tv)
            tv.setOnClickListener { v ->
                val e = (v as TextView).text.toString()
                HapticUtil.vibrate(v.context)
                EmojiRecents.remember(v.context.applicationContext, e)
                onPick?.invoke(e)
            }
            return vh
        }
        override fun onBindViewHolder(holder: VH, position: Int) { holder.tv.text = list[position] }
        override fun getItemCount() = list.size
    }
}
