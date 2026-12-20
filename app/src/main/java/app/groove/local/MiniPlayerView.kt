package app.groove.local

import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.media3.common.Player
import app.groove.local.databinding.ViewMiniPlayerBinding

class MiniPlayerView(ctx: Context, attrs: AttributeSet?) : FrameLayout(ctx, attrs) {
    private val b = ViewMiniPlayerBinding.inflate(LayoutInflater.from(ctx), this, true)
    private var player: Player? = null
    private var lastId: String? = null
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = refresh() }
    private val tick = object : Runnable { override fun run() { progress(); postDelayed(this, 500) } }

    init {
        visibility = View.GONE
        b.miniProgress.max = 1000
        b.root.setOnClickListener { context.startActivity(Intent(context, NowPlayingActivity::class.java)) }
        b.miniPlay.setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.play() } }
        setupSwipe()
    }

    /** 透明模式:播放栏亚克力背景 */
    fun refreshTransparent() {
        if (Prefs.isTransparent(context)) b.root.setBackgroundResource(R.drawable.acrylic_mini)
        else b.root.setBackgroundColor(context.getColor(R.color.mini_player))
    }

    /**
     * 透明模式下,歌名区域左滑上一首、右滑下一首。
     * 只挂在中间歌名区域,封面和播放按键不受影响;轻点照常进播放页。
     */
    private fun setupSwipe() {
        var downX = 0f
        var downY = 0f
        b.miniTextArea.setOnTouchListener { _, e ->
            if (!Prefs.isTransparent(context)) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    val threshold = 48 * resources.displayMetrics.density
                    when {
                        dx < -threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) -> player?.seekToPrevious()
                        dx > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) -> player?.seekToNext()
                        kotlin.math.abs(dx) < 12 * resources.displayMetrics.density ->
                            context.startActivity(Intent(context, NowPlayingActivity::class.java))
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
        refreshTransparent()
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
    }

    private fun progress() {
        val p = player ?: return
        val d = p.duration
        if (d > 0) b.miniProgress.progress = (p.currentPosition * 1000 / d).toInt()
    }
}
