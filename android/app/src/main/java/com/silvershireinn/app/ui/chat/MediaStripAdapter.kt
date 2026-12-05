package com.silvershireinn.app.ui.chat

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.silvershireinn.app.R
import com.silvershireinn.app.network.MediaAuth
import com.silvershireinn.app.repository.SharedFileInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** A square box (its height follows its width), for grid tiles. */
class SquareFrame(ctx: android.content.Context) : FrameLayout(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = super.onMeasure(widthMeasureSpec, widthMeasureSpec)
}

/**
 * The chat's photos and videos as real pictures (shared files, app and floating chat): a grid
 * that scrolls up and down. A tap opens it in the viewer, where you swipe left / right through
 * the rest.
 */
class MediaStripAdapter(
    private val onOpen: (SharedFileInfo) -> Unit
) : ListAdapter<SharedFileInfo, MediaStripAdapter.VH>(SharedFilesAdapter.DIFF) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob() + com.silvershireinn.app.utils.CrashGuard.coroutineHandler)

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        scope.cancel()
    }

    inner class VH(val box: FrameLayout, val iv: ImageView, val play: ImageView) : RecyclerView.ViewHolder(box) {
        var job: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        val m = (3 * d).toInt()
        val box = SquareFrame(ctx).apply {
            layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT).apply { setMargins(m, m, m, m) }
            background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(0xFF1C1C21.toInt()) }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            isClickable = true; isFocusable = true
            foreground = android.util.TypedValue().let { tv ->
                ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                if (tv.resourceId != 0) androidx.core.content.ContextCompat.getDrawable(ctx, tv.resourceId) else null
            }
        }
        val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        box.addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val play = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(0xFFFFFFFF.toInt())
            val p = (7 * d).toInt(); setPadding(p, p, p, p)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x88000000.toInt()) }
        }
        box.addView(play, FrameLayout.LayoutParams((34 * d).toInt(), (34 * d).toInt(), Gravity.CENTER))
        return VH(box, iv, play)
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val info = getItem(position)
        h.job?.cancel(); h.job = null
        val url = try { MediaAuth.fileUrl(info.fileId) } catch (_: Exception) { "" }
        val video = info.mimeType.startsWith("video/")
        h.play.visibility = if (video) android.view.View.VISIBLE else android.view.View.GONE
        h.box.contentDescription = (if (video) "Video " else "Photo ") + info.fileName
        if (!video) {
            h.iv.tag = null
            h.iv.load(url) { crossfade(true); size(320, 320); MediaAuth.headers().forEach { (k, v) -> addHeader(k, v) } }
        } else {
            val fid = info.fileId
            val hit = com.silvershireinn.app.utils.VideoThumbs.cached(fid)
            if (hit != null) h.iv.setImageBitmap(hit)
            else {
                h.iv.setImageDrawable(null)
                h.iv.tag = fid
                h.job = scope.launch {
                    val bmp = com.silvershireinn.app.utils.VideoThumbs.get(h.iv.context, fid, url)
                    if (h.iv.tag == fid && bmp != null) h.iv.setImageBitmap(bmp)
                }
            }
        }
        h.box.setOnClickListener { onOpen(info) }
    }
}
