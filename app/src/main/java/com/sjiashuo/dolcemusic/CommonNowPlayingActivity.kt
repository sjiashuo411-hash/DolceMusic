package com.sjiashuo.dolcemusic

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.Player
import com.sjiashuo.dolcemusic.databinding.ActivityNowPlayingCommonBinding
import java.util.concurrent.Executors

/** 常见播放器界面:灰底大封面卡片,底部睡眠计时器/歌词/收藏 */
class CommonNowPlayingActivity : BaseActivity() {
    private lateinit var b: ActivityNowPlayingCommonBinding
    private var player: Player? = null
    private var dragging = false
    private var lastId: String? = null
    private var lyricsShown = false
    private var lyricLines: List<LyricLine> = emptyList()
    private var lyricViews: List<TextView> = emptyList()
    private var currentLyric = -2
    private val handler = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = update() }
    private val tick = object : Runnable { override fun run() { progress(); handler.postDelayed(this, 250) } }

    private fun closeWithSlide() {
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(R.anim.np_hold, R.anim.np_exit)
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { closeWithSlide() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityNowPlayingCommonBinding.inflate(layoutInflater)
        setContentView(b.root)
        listOf(b.prev, b.next, b.repeat, b.shuffle).forEach { it.setColorFilter(Color.parseColor("#111111")) }
        b.back.setOnClickListener { closeWithSlide() }
        b.play.setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.play() } }
        b.prev.setOnClickListener { player?.seekToPrevious(); player?.play() }
        b.next.setOnClickListener { player?.seekToNext(); player?.play() }
        b.shuffle.setOnClickListener { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled; update() } }
        b.repeat.setOnClickListener {
            player?.let {
                it.repeatMode = when (it.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }; update()
            }
        }
        b.sleep.setOnClickListener { SleepTimer.showDialog(this) }
        b.lyricsBtn.setOnClickListener {
            lyricsShown = !lyricsShown
            b.lyricsScroll.visibility = if (lyricsShown) View.VISIBLE else View.GONE
            if (lyricsShown) loadLyrics()
        }
        b.favorite.setOnClickListener {
            val id = player?.currentMediaItem?.mediaId?.toLongOrNull() ?: return@setOnClickListener
            Prefs.toggleFavorite(this, id); Library.resortFavorites(this); update()
        }
        b.more.setOnClickListener { MoreMenu.show(this, b.more) }
        b.queueBtn.setColorFilter(Color.parseColor("#111111"))
        b.queueBtn.setOnClickListener { showQueue() }
        b.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) b.pos.text = fmt(p.toLong())
            }
            override fun onStartTrackingTouch(sb: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(sb: SeekBar) {
                dragging = false; player?.seekTo(sb.progress.toLong())
            }
        })
        PlayerConnection.whenReady(this) { c ->
            player = c; c.addListener(listener); update()
        }
    }

    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(tick) }
    override fun onDestroy() { player?.removeListener(listener); super.onDestroy() }

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private fun progress() {
        val p = player ?: return
        if (!dragging) {
            val dur = p.duration.coerceAtLeast(0)
            b.seek.max = dur.toInt().coerceAtLeast(1)
            b.seek.progress = p.currentPosition.toInt()
            b.pos.text = fmt(p.currentPosition); b.dur.text = fmt(dur)
        }
        if (lyricsShown && lyricLines.isNotEmpty()) highlightLyric(p.currentPosition)
    }

    private fun highlightLyric(pos: Long) {
        var idx = lyricLines.indexOfLast { it.timeMs <= pos }
        if (idx < 0) idx = 0
        if (idx == currentLyric) return
        currentLyric = idx
        lyricViews.forEachIndexed { i, v ->
            v.setTextColor(if (i == idx) Color.parseColor("#0A0A0A") else Color.parseColor("#5A646E"))
            v.textSize = if (i == idx) 30f else 26f
        }
        lyricViews.getOrNull(idx)?.let { v ->
            b.lyricsScroll.smoothScrollTo(0, (v.top - b.lyricsScroll.height / 3).coerceAtLeast(0))
        }
    }

    private fun showQueue() {
        val p = player ?: return
        val titles = (0 until p.mediaItemCount).map { i ->
            val item = p.getMediaItemAt(i)
            val song = Library.songs.firstOrNull { it.id.toString() == item.mediaId }
            (if (i == p.currentMediaItemIndex) "▶ " else "") + (song?.title ?: item.mediaMetadata.title ?: "")
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.now_playing)
            .setItems(titles.toTypedArray()) { _, which -> p.seekTo(which, 0L); p.play() }
            .show().also { Fonts.applyDialog(it) }
    }

    private fun update() {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        b.play.setImageResource(if (p.isPlaying) R.drawable.pause_light else R.drawable.play_light)
        b.shuffle.alpha = if (p.shuffleModeEnabled) 1f else 0.35f
        b.repeat.alpha = if (p.repeatMode == Player.REPEAT_MODE_OFF) 0.35f else 1f
        b.repeat.setImageResource(if (p.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        val id = item.mediaId.toLongOrNull()
        val fav = id != null && Prefs.isFavorite(this, id)
        b.favorite.setImageResource(if (fav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        b.favorite.setColorFilter(Color.parseColor("#111111"))
        if (item.mediaId != lastId) {
            lastId = item.mediaId
            val song = Library.songs.firstOrNull { it.id.toString() == item.mediaId }
            b.title.text = song?.title ?: item.mediaMetadata.title ?: ""
            b.artist.text = song?.artist ?: item.mediaMetadata.artist ?: ""
            if (song != null) ArtLoader.load(b.art, song, 1024) else ArtLoader.load(b.art, item, 1024)
            applyCoverColor(song)
            if (lyricsShown) loadLyrics()
            progress()
        }
    }

    /** 背景按专辑图取色:封面平均色调成灰调铺满,跟参考图一样 */
    private fun applyCoverColor(song: Song?) {
        val item = player?.currentMediaItem ?: return
        pool.execute {
            val bmp = when {
                song != null && CustomSongs.coverFile(applicationContext, song.id).exists() ->
                    android.graphics.BitmapFactory.decodeFile(CustomSongs.coverFile(applicationContext, song.id).path)
                song != null -> ArtLoader.embedded(applicationContext, song.uri, 128)
                else -> item.localConfiguration?.uri?.let { ArtLoader.embedded(applicationContext, it, 128) }
            } ?: return@execute
            val small = android.graphics.Bitmap.createScaledBitmap(bmp, 16, 16, true)
            var r = 0L; var g = 0L; var bl = 0L
            for (x in 0 until 16) for (y in 0 until 16) {
                val c = small.getPixel(x, y); r += Color.red(c); g += Color.green(c); bl += Color.blue(c)
            }
            val n = 256L
            // 向中灰靠拢,保证黑字可读
            fun mix(v: Long) = ((v / n) * 0.45 + 128 * 0.55).toInt().coerceIn(96, 176)
            val bg = Color.rgb(mix(r), mix(g), mix(bl))
            runOnUiThread { b.root.setBackgroundColor(bg) }
        }
    }

    private fun loadLyrics() {
        val item = player?.currentMediaItem ?: return
        val song = Library.songs.firstOrNull { it.id.toString() == item.mediaId }
        val dur = player?.duration ?: 0L
        pool.execute {
            val lines = Lyrics.load(applicationContext, song?.fileName, song?.title, song?.path,
                song?.uri?.toString(), dur)
            runOnUiThread {
                lyricLines = lines; currentLyric = -2
                b.lyricsList.removeAllViews()
                if (lines.isEmpty()) {
                    lyricViews = emptyList()
                    b.lyricsList.addView(TextView(this).apply {
                        text = getString(R.string.no_lyrics); textSize = 20f
                        gravity = android.view.Gravity.CENTER; setTextColor(Color.parseColor("#3A444E"))
                    })
                } else {
                    lyricViews = lines.map { line ->
                        TextView(this).apply {
                            text = line.text; textSize = 26f
                            gravity = android.view.Gravity.CENTER
                            setTextColor(Color.parseColor("#5A646E"))
                            setPadding(0, 26, 0, 26)
                        }.also { b.lyricsList.addView(it) }
                    }
                }
            }
        }
    }
}
