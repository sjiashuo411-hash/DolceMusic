package app.groove.local

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.animation.DecelerateInterpolator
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
    private var lastArtKey: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = update() }
    private val tick = object : Runnable { override fun run() { progress(); handler.postDelayed(this, 200) } }

    // 歌词(高级设置里打开后,自动读与歌曲同名的 .lrc)
    private var lyricLines: List<LyricLine> = emptyList()
    private var lyricViews: List<TextView> = emptyList()
    private var lyricsForId: String? = null
    private var currentLyricIndex = -2
    private var userScrolledLyricsAt = 0L
    private val lyricsPool = Executors.newSingleThreadExecutor()
    private val lyricAnimators = java.util.WeakHashMap<TextView, ValueAnimator>()
    private var lyricScrollAnimator: ValueAnimator? = null
    // 背景模糊时歌词当前行的突出色(封面主色);未开启模糊时为白色
    private var lyricAccent: Int = Color.WHITE
    private val bgPool = Executors.newSingleThreadExecutor()
    private var blurCacheKey: String? = null
    private var blurCache: BgBlur.Result? = null
    private var lastPlaying: Boolean? = null
    private var lastShuffle: Boolean? = null
    private var lastRepeat: Int? = null
    private var lastDuration: Long = -1L
    private var lastPosSecond: Long = -1L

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
        applyLiquidGlass()
        // 用户手动滑动歌词时,几秒内不自动滚动,免得跟手指抢
        b.lyricsScroll.setOnTouchListener { _, _ ->
            userScrolledLyricsAt = System.currentTimeMillis()
            false
        }
    }

    override fun onResume() {
        super.onResume()
        applyLiquidGlass()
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
        lyricAnimators.values.forEach { it.cancel() }
        lyricScrollAnimator?.cancel()
        lyricsPool.shutdown()
        bgPool.shutdown()
        super.onDestroy()
    }

    /** 液态玻璃:播放主界面按键变玻璃水滴(播放键更晶莹),按下放大跟随手指、松手弹性回弹 */
    private var glassApplied = false
    private fun applyLiquidGlass() {
        if (!Prefs.isLiquidGlass(this) || glassApplied) return
        glassApplied = true
        listOf(b.shuffle, b.prev, b.next, b.repeat, b.back).forEach { btn ->
            btn.background = null
            btn.glassEnabled = true
            LiquidGlass.dropletPress(btn, 1.15f)
        }
        b.play.background = null
        b.play.glassEnabled = true
        LiquidGlass.dropletPress(b.play, 1.18f)
        refreshGlassBackdrop()
    }

    /** 把当前背景图喂给玻璃水滴做折射采样 */
    private fun refreshGlassBackdrop() {
        if (!glassApplied) return
        val bmp = (b.art.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        listOf(b.shuffle, b.prev, b.play, b.next, b.repeat, b.back).forEach { it.setBackdrop(bmp) }
    }

    private fun update() {
        val p = player ?: return
        val item = p.currentMediaItem ?: run { finish(); return }
        // 只在变化时更新控件,避免播放器频繁事件导致重复布局,更流畅
        if (item.mediaId != lastId) {
            lastId = item.mediaId
            b.title.text = item.mediaMetadata.title
            b.artist.text = item.mediaMetadata.artist
            lastPosSecond = -1L
        }
        // 背景:默认歌曲有封面显示封面、没有显示所选背景;
        // 打开「始终显示背景图」后,无论有没有封面都显示所选背景图;
        // 打开「背景图模糊」后,背景按封面/背景图颜色模糊压暗,歌词用封面主色突出
        val bgAlways = Prefs.isBgAlways(this)
        val bgBlur = Prefs.isBgBlur(this)
        val artKey = item.mediaId + "|" + bgAlways + "|" + bgBlur + "|" + Backgrounds.selected(this)
        if (artKey != lastArtKey) {
            lastArtKey = artKey
            when {
                bgBlur -> loadBlurredBackground(item, bgAlways, artKey)
                bgAlways -> {
                    applyLyricAccent(Color.WHITE)
                    b.art.setTag(R.id.art_tag, artKey)
                    b.art.setImageDrawable(Backgrounds.drawable(this))
                }
                else -> {
                    applyLyricAccent(Color.WHITE)
                    ArtLoader.load(b.art, item, 1024, 0) { Backgrounds.drawable(this) }
                }
            }
        }
        ensureLyrics(item)
        if (glassApplied) b.art.postDelayed({ refreshGlassBackdrop() }, 700)
        if (p.isPlaying != lastPlaying) {
            lastPlaying = p.isPlaying
            b.play.setImageResource(if (p.isPlaying) R.drawable.pause_light else R.drawable.play_light)
        }
        if (p.shuffleModeEnabled != lastShuffle) {
            lastShuffle = p.shuffleModeEnabled
            tint(b.shuffle, p.shuffleModeEnabled)
        }
        if (p.repeatMode != lastRepeat) {
            lastRepeat = p.repeatMode
            b.repeat.setImageResource(if (p.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
            tint(b.repeat, p.repeatMode != Player.REPEAT_MODE_OFF)
        }
        val d = p.duration.coerceAtLeast(0L)
        if (d != lastDuration) {
            lastDuration = d
            b.seek.max = d.toInt(); b.dur.text = fmt(d)
        }
        progress()
    }

    /**
     * 背景模糊:后台线程取封面(或所选背景图)缩小模糊压暗后显示,
     * 歌词层不受影响;提取的封面主色用于突出当前歌词行和进度条。
     * 结果按歌曲+设置缓存,切回同一首歌不重复计算。
     */
    private fun loadBlurredBackground(item: MediaItem, bgAlways: Boolean, artKey: String) {
        blurCache?.takeIf { blurCacheKey == artKey }?.let { cached ->
            b.art.setTag(R.id.art_tag, artKey)
            b.art.setImageBitmap(cached.bitmap)
            applyLyricAccent(cached.accent)
            return
        }
        val app = applicationContext
        val uri = item.localConfiguration?.uri
        try {
            bgPool.execute {
                val result = try {
                    val src = if (bgAlways || uri == null) Backgrounds.bitmap(app)
                              else ArtLoader.cover(app, uri, 512) ?: Backgrounds.bitmap(app)
                    src?.let { BgBlur.process(it) }
                } catch (e: Exception) { null }
                runOnUiThread {
                    if (isDestroyed || lastArtKey != artKey) return@runOnUiThread
                    if (result != null) {
                        blurCacheKey = artKey; blurCache = result
                        b.art.setTag(R.id.art_tag, artKey)
                        b.art.setImageBitmap(result.bitmap)
                        applyLyricAccent(result.accent)
                        refreshGlassBackdrop()
                    } else {
                        // 模糊失败就退回普通背景,绝不留黑屏
                        applyLyricAccent(Color.WHITE)
                        if (bgAlways) b.art.setImageDrawable(Backgrounds.drawable(this))
                        else ArtLoader.load(b.art, item, 1024, 0) { Backgrounds.drawable(this) }
                    }
                }
            }
        } catch (e: Exception) { /* 线程池已关闭(页面销毁中),忽略 */ }
    }

    /** 歌词突出色:当前行和进度条跟随封面主色;关闭模糊时恢复白色/主题色 */
    private fun applyLyricAccent(accent: Int) {
        if (lyricAccent == accent) return
        lyricAccent = accent
        val tint = android.content.res.ColorStateList.valueOf(
            if (accent == Color.WHITE) getColor(R.color.theme) else accent
        )
        b.seek.progressTintList = tint
        b.seek.thumbTintList = tint
        if (currentLyricIndex in lyricViews.indices) {
            animateLyric(lyricViews[currentLyricIndex], 20f, accent)
        }
    }

    private fun progress() {
        val p = player ?: return
        if (dragging) return
        val pos = p.currentPosition
        b.seek.progress = pos.toInt()
        if (pos / 1000 != lastPosSecond) {
            lastPosSecond = pos / 1000
            b.pos.text = fmt(pos)
        }
        highlightLyric(pos)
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
        try { lyricsPool.execute {
            val lines = try { Lyrics.load(app, fileName, title, path, uri, duration) } catch (e: Exception) { emptyList() }
            runOnUiThread {
                if (isDestroyed || lyricsForId != forId) return@runOnUiThread
                showLyrics(lines)
                player?.let { highlightLyric(it.currentPosition) }
            }
        } } catch (e: Exception) { /* 线程池已关闭(页面销毁中),忽略 */ }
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

    /**
     * 歌词切换丝滑:当前行字号/颜色用动画渐变放大,上一行渐变缩小,
     * 滚动用减速动画平滑跟随,不再瞬间跳变。
     */
    private fun highlightLyric(positionMs: Long) {
        if (lyricLines.isEmpty() || lyricViews.isEmpty()) return
        var index = lyricLines.binarySearch { it.timeMs.compareTo(positionMs) }
        index = if (index >= 0) index else -index - 2
        if (index == currentLyricIndex) return
        val prev = currentLyricIndex
        currentLyricIndex = index
        if (prev in lyricViews.indices) {
            lyricViews[prev].typeface = Typeface.DEFAULT
            animateLyric(lyricViews[prev], 15f, getColor(R.color.white_60))
        }
        if (index < 0) return
        val target = lyricViews[index]
        target.typeface = Typeface.DEFAULT_BOLD
        animateLyric(target, 20f, lyricAccent)
        if (System.currentTimeMillis() - userScrolledLyricsAt < 5000) return
        b.lyricsScroll.post {
            val y = (target.top - b.lyricsScroll.height / 2 + target.height / 2).coerceAtLeast(0)
            // 首次定位或大幅跳跃(拖动进度)直接到位,逐行切换才平滑滚动
            if (prev < 0 || kotlin.math.abs(index - prev) > 3) {
                lyricScrollAnimator?.cancel()
                b.lyricsScroll.scrollTo(0, y)
            } else {
                animateLyricScroll(y)
            }
        }
    }

    private fun animateLyric(v: TextView, targetSizeSp: Float, targetColor: Int) {
        lyricAnimators.remove(v)?.cancel()
        val startSize = v.textSize / resources.displayMetrics.scaledDensity
        val startColor = v.currentTextColor
        if (kotlin.math.abs(startSize - targetSizeSp) < 0.1f && startColor == targetColor) {
            v.textSize = targetSizeSp; v.setTextColor(targetColor); return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                v.textSize = startSize + (targetSizeSp - startSize) * f
                v.setTextColor(blendColor(startColor, targetColor, f))
            }
        }
        lyricAnimators[v] = anim
        anim.start()
    }

    private fun animateLyricScroll(targetY: Int) {
        lyricScrollAnimator?.cancel()
        val startY = b.lyricsScroll.scrollY
        if (startY == targetY) return
        lyricScrollAnimator = ValueAnimator.ofInt(startY, targetY).apply {
            duration = 450
            interpolator = DecelerateInterpolator()
            addUpdateListener { a -> b.lyricsScroll.scrollTo(0, a.animatedValue as Int) }
            start()
        }
    }

    private fun blendColor(from: Int, to: Int, f: Float): Int {
        fun ch(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * f).toInt().coerceIn(0, 255)
        }
        return Color.argb(ch(24), ch(16), ch(8), ch(0))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tint(v: ImageButton, on: Boolean) = v.setColorFilter(getColor(if (on) R.color.theme else R.color.white_60))
    private fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
}
