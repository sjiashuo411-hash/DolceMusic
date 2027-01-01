package com.sjiashuo.dolcemusic

import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.media3.common.Player
import com.sjiashuo.dolcemusic.databinding.ViewMiniPlayerBinding

class MiniPlayerView(ctx: Context, attrs: AttributeSet?) : FrameLayout(ctx, attrs) {
    private val b = ViewMiniPlayerBinding.inflate(LayoutInflater.from(ctx), this, true)
    private var player: Player? = null
    private var lastId: String? = null
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = refresh() }
    private val tick = object : Runnable { override fun run() { progress(); postDelayed(this, 500) } }

    init {
        visibility = View.GONE
        b.miniProgress.max = 1000
        b.root.setOnClickListener { openNowPlaying() }
        b.miniPlay.setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.play() } }
        setupSwipe()
        b.miniNext.setOnClickListener { player?.seekToNext() }
        b.root.outlineProvider = rounded(32f)
        b.root.clipToOutline = true
        b.miniArt.outlineProvider = rounded(10f)
        b.miniArt.clipToOutline = true
    }

    private fun rounded(radius: Float) = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, o: android.graphics.Outline) =
            o.setRoundRect(0, 0, v.width, v.height, radius * resources.displayMetrics.density)
    }

    /** 播放条悬浮在内容上方,给列表留出底部空间 */
    private fun padLists(v: View) {
        if (v is androidx.recyclerview.widget.RecyclerView) {
            val bottom = if (visibility == View.VISIBLE) height else 0
            if (v.paddingBottom != bottom) {
                v.clipToPadding = false
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottom)
            }
        }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) padLists(v.getChildAt(i))
    }

    /** 点底部音乐栏:播放页一镜到底向上展开 */
    private fun openNowPlaying() {
        context.startActivity(Intent(context, NowPlayingActivity::class.java))
        (context as? android.app.Activity)?.overridePendingTransition(R.anim.np_enter, R.anim.np_hold)
    }

    /**
     * 歌名区域左滑上一首、右滑下一首。
     * 只挂在中间歌名区域,封面和播放按键不受影响;轻点照常进播放页。
     */
    private fun setupSwipe() {
        var downX = 0f
        var downY = 0f
        b.miniTextArea.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    val threshold = 48 * resources.displayMetrics.density
                    when {
                        dx < -threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) -> { player?.seekToPrevious(); player?.play() }
                        dx > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) -> { player?.seekToNext(); player?.play() }
                        kotlin.math.abs(dx) < 12 * resources.displayMetrics.density -> openNowPlaying()
                    }
                    true
                }
                else -> true
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        PlayerConnection.whenReady(context) { c ->
            if (!isAttachedToWindow) return@whenReady
            player = c; c.addListener(listener); refresh()
        }
        post(tick)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        player?.removeListener(listener); player = null
        removeCallbacks(tick)
    }

    private fun refresh() {
        val p = player ?: return
        val item = p.currentMediaItem
        visibility = if (item == null) View.GONE else View.VISIBLE
        if (item != null && item.mediaId != lastId) {
            lastId = item.mediaId
            b.miniTitle.text = item.mediaMetadata.title
            b.miniArtist.text = item.mediaMetadata.artist
            ArtLoader.load(b.miniArt, item, 160)
        }
        b.miniPlay.setImageResource(if (p.isPlaying) R.drawable.pause_light else R.drawable.play_light)
        progress()
        b.miniGlass.invalidate()
    }

    private fun progress() {
        (parent as? View)?.let { padLists(it) }
        b.miniGlass.invalidate()
        val p = player ?: return
        val d = p.duration
        if (d > 0) b.miniProgress.progress = (p.currentPosition * 1000 / d).toInt()
    }
}
