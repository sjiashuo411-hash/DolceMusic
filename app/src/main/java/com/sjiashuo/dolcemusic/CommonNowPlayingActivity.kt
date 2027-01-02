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
            if (lyricsShown) loadLyrics()
            progress()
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
                b.lyricsList.removeAllViews()
                if (lines.isEmpty()) {
                    b.lyricsList.addView(TextView(this).apply {
                        text = getString(R.string.no_lyrics); textSize = 16f; setTextColor(Color.DKGRAY)
                    })
                } else lines.forEach { line ->
                    b.lyricsList.addView(TextView(this).apply {
                        text = line.text; textSize = 17f; setTextColor(Color.parseColor("#222222"))
                        setPadding(0, 10, 0, 10)
                    })
                }
            }
        }
    }
}
