package app.groove.local

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageButton
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.media3.common.Player
import app.groove.local.databinding.ActivityNowPlayingBinding

class NowPlayingActivity : AppCompatActivity() {
    private lateinit var b: ActivityNowPlayingBinding
    private var player: Player? = null
    private var started = false
    private var dragging = false
    private var lastId: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = update() }
    private val tick = object : Runnable { override fun run() { progress(); handler.postDelayed(this, 500) } }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT
        b = ActivityNowPlayingBinding.inflate(layoutInflater); setContentView(b.root)
        // 正在播放页始终是深色封面背景,状态栏/导航栏图标保持浅色(白天模式下也一样)
        WindowCompat.getInsetsController(window, b.root).let { it.isAppearanceLightStatusBars = false; it.isAppearanceLightNavigationBars = false }
        b.back.setOnClickListener { finish() }
        b.play.setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.play() } }
        b.prev.setOnClickListener { player?.seekToPrevious() }
        b.next.setOnClickListener { player?.seekToNext() }
        b.shuffle.setOnClickListener { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        b.repeat.setOnClickListener {
            player?.let {
                it.repeatMode = when (it.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }
        }
        b.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) b.pos.text = fmt(p.toLong()) }
            override fun onStartTrackingTouch(sb: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(sb: SeekBar) { dragging = false; player?.seekTo(sb.progress.toLong()) }
        })
    }

    override fun onResume() {
        super.onResume()
        // 下雪插件:开关打开才显示,关闭则不生效
        b.snow.visibility = if (Prefs.isSnow(this)) android.view.View.VISIBLE else android.view.View.GONE
    }

    override fun onStart() {
        super.onStart()
        started = true
        PlayerConnection.whenReady(this) { c ->
            if (started && player == null) {
                player = c; c.addListener(listener); lastId = null; update(); handler.post(tick)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        started = false
        player?.removeListener(listener); player = null
        handler.removeCallbacks(tick)
    }

    private fun update() {
        val p = player ?: return
        val item = p.currentMediaItem ?: run { finish(); return }
        b.title.text = item.mediaMetadata.title
        b.artist.text = item.mediaMetadata.artist
        if (item.mediaId != lastId) {
            lastId = item.mediaId
            // 换背景:开启"始终使用"时直接显示所选背景,否则歌曲没有封面时才显示
            if (Backgrounds.always(this)) b.art.setImageDrawable(Backgrounds.drawable(this))
            else ArtLoader.load(b.art, item, 1024, 0) { Backgrounds.drawable(this) }
        }
        b.play.setImageResource(if (p.isPlaying) R.drawable.pause_light else R.drawable.play_light)
        tint(b.shuffle, p.shuffleModeEnabled)
        b.repeat.setImageResource(if (p.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        tint(b.repeat, p.repeatMode != Player.REPEAT_MODE_OFF)
        val d = p.duration.coerceAtLeast(0L)
        b.seek.max = d.toInt(); b.dur.text = fmt(d)
        progress()
    }

    private fun progress() {
        val p = player ?: return
        if (dragging) return
        b.seek.progress = p.currentPosition.toInt()
        b.pos.text = fmt(p.currentPosition)
    }

    private fun tint(v: ImageButton, on: Boolean) = v.setColorFilter(getColor(if (on) R.color.theme else R.color.white_60))
    private fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
}