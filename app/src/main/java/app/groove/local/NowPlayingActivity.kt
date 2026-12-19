package app.groove.local

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.groove.local.databinding.ActivityNowPlayingBinding
import java.util.concurrent.Executors

class NowPlayingActivity : AppCompatActivity() {
    private lateinit var b: ActivityNowPlayingBinding
    private var player: Player? = null
    private var started = false
    private var dragging = false
    private var lastId: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = update() }
    private val tick = object : Runnable { override fun run() { progress(); handler.postDelayed(this, 500) } }

    // 歌词(高级设置里打开后,自动读与歌曲同名的 .lrc)
    private var lyricLines: List<LyricLine> = emptyList()
    private var lyricViews: List<TextView> = emptyList()
    private var lyricsForId: String? = null
    private var currentLyricIndex = -2
    private var userScrolledLyricsAt = 0L
    private val lyricsPool = Executors.newSingleThreadExecutor()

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
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) { b.pos.text = fmt(p.toLong()); highlightLyric(p.toLong()) }
            }
            override fun onStartTrackingTouch(sb: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(sb: SeekBar) { dragging = false; player?.seekTo(sb.progress.toLong()) }
        })
        // 用户手动滑动歌词时,几秒内不自动滚动,免得跟手指抢
        b.lyricsScroll.setOnTouchListener { _, _ ->
            userScrolledLyricsAt = System.currentTimeMillis()
            false
        }
    }

    override fun onResume() {
        super.onResume()
        // 下雪插件:开关打开才显示,关闭则不生效
        b.snow.visibility = if (Prefs.isSnow(this)) View.VISIBLE else View.GONE
        // 从设置回来时歌词开关可能变了,刷新一次
        if (player?.currentMediaItem != null) update()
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

    override fun onDestroy() {
        lyricsPool.shutdown()
        super.onDestroy()
    }

    private fun update() {
        val p = player ?: return
        val item = p.currentMediaItem ?: run { finish(); return }
        b.title.text = item.mediaMetadata.title
        b.artist.text = item.mediaMetadata.artist
        if (item.mediaId != lastId) {
            lastId = item.mediaId
            // 背景:歌曲有封面就显示封面图,没有封面才显示设置里选的默认背景
            ArtLoader.load(b.art, item, 1024, 0) { Backgrounds.drawable(this) }
        }
        ensureLyrics(item)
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
        highlightLyric(p.currentPosition)
    }

    /** 歌词开关打开时,按当前歌曲加载同名 .lrc;关闭时整块隐藏 */
    private fun ensureLyrics(item: MediaItem) {
        if (!Prefs.isLyrics(this)) {
            if (lyricsForId != null || b.lyricsScroll.visibility != View.GONE) {
                lyricsForId = null
                lyricLines = emptyList(); lyricViews = emptyList(); currentLyricIndex = -2
                b.lyricsList.removeAllViews()
                b.lyricsScroll.visibility = View.GONE
            }
            return
        }
        if (lyricsForId == item.mediaId) return
        lyricsForId = item.mediaId
        lyricLines = emptyList(); lyricViews = emptyList(); currentLyricIndex = -2
        b.lyricsList.removeAllViews()
        b.lyricsScroll.visibility = View.VISIBLE
        val app = applicationContext
        val extras = item.mediaMetadata.extras
        val fileName = extras?.getString("fileName")
        val path = extras?.getString("path")
        val title = item.mediaMetadata.title?.toString()
        val forId = item.mediaId
        // 播放器只能在主线程访问,必须先在这里取好再进后台线程,
        // 否则 Media3 会抛 "Player is accessed on the wrong thread" 导致闪退
        val uri = item.localConfiguration?.uri?.toString()
        val duration = player?.duration?.takeIf { it > 0 } ?: 0L
        lyricsPool.execute {
            val lines = try { Lyrics.load(app, fileName, title, path, uri, duration) } catch (e: Exception) { emptyList() }
            runOnUiThread {
                if (isDestroyed || lyricsForId != forId) return@runOnUiThread
                showLyrics(lines)
                player?.let { highlightLyric(it.currentPosition) }
            }
        }
    }

    /** 歌词左对齐显示在播放界面中部,当前唱到的那行放大加粗 */
    private fun showLyrics(allLines: List<LyricLine>) {
        // 内嵌歌词异常时可能有上万行,截断避免创建过多 TextView 卡死
        val lines = allLines.take(1000)
        lyricLines = lines
        currentLyricIndex = -2
        b.lyricsList.removeAllViews()
        if (lines.isEmpty()) {
            lyricViews = emptyList()
            b.lyricsList.addView(lyricTextView(getString(R.string.lyrics_none), dim = true))
            return
        }
        lyricViews = lines.map { line ->
            lyricTextView(line.text, dim = false).also { b.lyricsList.addView(it) }
        }
        b.lyricsScroll.post { b.lyricsScroll.scrollTo(0, 0) }
    }

    private fun lyricTextView(text: String, dim: Boolean): TextView {
        val v = TextView(this)
        v.text = text
        v.gravity = Gravity.START
        v.textSize = 15f
        v.setTextColor(if (dim) getColor(R.color.white_40) else getColor(R.color.white_60))
        v.setPadding(0, dp(7), 0, dp(7))
        v.setShadowLayer(6f, 0f, 2f, Color.argb(160, 0, 0, 0))
        return v
    }

    private fun highlightLyric(positionMs: Long) {
        if (lyricLines.isEmpty() || lyricViews.isEmpty()) return
        var index = lyricLines.binarySearch { it.timeMs.compareTo(positionMs) }
        index = if (index >= 0) index else -index - 2
        if (index == currentLyricIndex) return
        currentLyricIndex = index
        lyricViews.forEachIndexed { i, v ->
            if (i == index) {
                v.textSize = 20f
                v.typeface = Typeface.DEFAULT_BOLD
                v.setTextColor(Color.WHITE)
            } else {
                v.textSize = 15f
                v.typeface = Typeface.DEFAULT
                v.setTextColor(getColor(R.color.white_60))
            }
        }
        if (index < 0) return
        if (System.currentTimeMillis() - userScrolledLyricsAt < 5000) return
        val target = lyricViews[index]
        b.lyricsScroll.post {
            val y = target.top - b.lyricsScroll.height / 2 + target.height / 2
            b.lyricsScroll.smoothScrollTo(0, y.coerceAtLeast(0))
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tint(v: ImageButton, on: Boolean) = v.setColorFilter(getColor(if (on) R.color.theme else R.color.white_60))
    private fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
}
