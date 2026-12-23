package com.sjiashuo.dolcemusic

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())

    /** 每 3 秒保存一次播放进度,退出/被系统杀掉后也能恢复到上次没播完的位置 */
    private val saveTick = object : Runnable {
        override fun run() {
            session?.player?.let { PlayerConnection.saveLast(this@PlaybackService, it) }
            handler.postDelayed(this, 3000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        VisualizerTap.enabled = Prefs.isVisualizer(this)
        // 音频可视化直接分析播放器解码出的 PCM,不需要麦克风权限;开关关着时不分析
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(VisualizerAnalyzer())))
                    .build()
            }
        }
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        EqEngine.attach(this, player.audioSessionId)
        // 切歌后自动播放:无论暂停状态下点按键、滑动播放栏,还是通知栏/耳机切歌,
        // seekToNext/seekToPrevious 都顺带 play(),不再切过去还停着
        val wrapped = object : ForwardingPlayer(player) {
            override fun seekToNext() { super.seekToNext(); play() }
            override fun seekToNextMediaItem() { super.seekToNextMediaItem(); play() }
            override fun seekToPrevious() { super.seekToPrevious(); play() }
            override fun seekToPreviousMediaItem() { super.seekToPreviousMediaItem(); play() }
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { EqEngine.attach(this@PlaybackService, audioSessionId) }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                PlayerConnection.saveLast(this@PlaybackService, player)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                PlayerConnection.saveLast(this@PlaybackService, player)
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                PlayerConnection.saveLast(this@PlaybackService, player)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) PlayerConnection.clearLast(this@PlaybackService)
                else PlayerConnection.saveLast(this@PlaybackService, player)
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, NowPlayingActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, wrapped).setSessionActivity(open).setBitmapLoader(DolceBitmapLoader(this)).build()
        handler.post(saveTick)
    }

    override fun onGetSession(info: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p != null) PlayerConnection.saveLast(this, p)
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveTick)
        session?.player?.let { PlayerConnection.saveLast(this, it) }
        EqEngine.release()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

object PlayerConnection {
    private var controller: MediaController? = null
    private var future: Any? = null
    private val waiting = ArrayList<(MediaController) -> Unit>()

    fun whenReady(ctx: Context, block: (MediaController) -> Unit) {
        controller?.let { if (it.isConnected) { block(it); return } else { it.release(); controller = null; future = null } }
        waiting.add(block)
        if (future != null) return
        val app = ctx.applicationContext
        val f = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            try {
                val c = f.get(); controller = c
                val w = ArrayList(waiting); waiting.clear(); w.forEach { it(c) }
            } catch (e: Exception) { future = null; waiting.clear() }
        }, ContextCompat.getMainExecutor(app))
    }

    fun play(ctx: Context, songs: List<Song>, index: Int, shuffle: Boolean = false) = whenReady(ctx) { c ->
        if (shuffle) c.shuffleModeEnabled = true
        c.setMediaItems(songs.map(::item), index, 0L); c.prepare(); c.play()
    }

    private fun item(s: Song) = MediaItem.Builder().setMediaId(s.id.toString()).setUri(s.uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album).setArtworkUri(DolceBitmapLoader.artUri(s.uri))
            .setExtras(Bundle().apply { putLong("albumId", s.albumId); putString("fileName", s.fileName); putString("path", s.path) }).build()).build()

    /** 保存当前队列、歌曲、进度和播放模式,供下次启动恢复和桌面小组件显示 */
    fun saveLast(ctx: Context, player: Player) {
        if (player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_ENDED) { clearLast(ctx); return }
        val current = player.currentMediaItem ?: return
        val sp = Prefs.sp(ctx)
        val songId = current.mediaId.toLongOrNull() ?: -1L
        val changed = sp.getLong("last_song_id", -1L) != songId ||
            sp.getBoolean("last_playing", false) != player.isPlaying
        val ids = (0 until player.mediaItemCount).joinToString(",") { player.getMediaItemAt(it).mediaId }
        sp.edit()
            .putString("last_queue", ids)
            .putLong("last_song_id", songId)
            .putInt("last_index", player.currentMediaItemIndex)
            .putLong("last_position", player.currentPosition.coerceAtLeast(0L))
            .putBoolean("last_shuffle", player.shuffleModeEnabled)
            .putInt("last_repeat", player.repeatMode)
            .putString("last_title", current.mediaMetadata.title?.toString())
            .putString("last_artist", current.mediaMetadata.artist?.toString())
            .putString("last_uri", current.localConfiguration?.uri?.toString())
            .putLong("last_album_id", current.mediaMetadata.extras?.getLong("albumId", -1L) ?: -1L)
            .putBoolean("last_playing", player.isPlaying)
            .apply()
        if (changed) DolceWidgetProvider.updateAll(ctx)
    }

    fun clearLast(ctx: Context) {
        Prefs.sp(ctx).edit()
            .remove("last_queue").remove("last_song_id").remove("last_index")
            .remove("last_position").remove("last_shuffle").remove("last_repeat")
            .remove("last_title").remove("last_artist").remove("last_uri").remove("last_album_id")
            .putBoolean("last_playing", false)
            .apply()
        DolceWidgetProvider.updateAll(ctx)
    }

    /**
     * 启动时恢复上次没播完的音乐:底部播放条显示那首歌并停在上次进度,
     * 不自动播放,点播放按钮继续。播放器里已有歌曲时不做任何事。
     * 调用前需先 Library.load(),以便按歌曲 id 找回文件。
     */
    fun restoreLast(ctx: Context, autoplay: Boolean = false) {
        // 还没扫描过就不恢复,歌曲必须先扫描才能有
        if (!Prefs.isScanDone(ctx)) return
        // 小组件点播放时音乐库可能还没加载,先在后台加载再恢复
        if (Library.songs.isEmpty()) {
            Thread {
                Library.load(ctx.applicationContext)
                ContextCompat.getMainExecutor(ctx).execute { restoreLoaded(ctx, autoplay) }
            }.start()
            return
        }
        restoreLoaded(ctx, autoplay)
    }

    private fun restoreLoaded(ctx: Context, autoplay: Boolean) = whenReady(ctx) { c ->
        if (c.mediaItemCount > 0) {
            if (autoplay) c.play()
            return@whenReady
        }
        val sp = Prefs.sp(ctx)
        val ids = sp.getString("last_queue", null)
            ?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return@whenReady
        if (ids.isEmpty()) return@whenReady
        val byId = Library.songs.associateBy { it.id }
        var songs = ids.mapNotNull { byId[it] }
        if (songs.isEmpty()) {
            // 外部打开的音频文件不在曲库里,按保存的 uri/标题恢复,底部播放条留下痕迹
            val uri = sp.getString("last_uri", null)?.let { android.net.Uri.parse(it) }
                ?: return@whenReady
            songs = listOf(Song(
                sp.getLong("last_song_id", -1L),
                sp.getString("last_title", null) ?: "",
                sp.getString("last_artist", null) ?: "",
                "", sp.getLong("last_album_id", -1L), 0, uri
            ))
        }
        val savedId = sp.getLong("last_song_id", -1L)
        val found = songs.indexOfFirst { it.id == savedId }
        val index = if (found >= 0) found else sp.getInt("last_index", 0).coerceIn(songs.indices)
        val position = sp.getLong("last_position", 0L).coerceAtLeast(0L)
        c.shuffleModeEnabled = sp.getBoolean("last_shuffle", false)
        c.repeatMode = sp.getInt("last_repeat", Player.REPEAT_MODE_OFF)
        c.setMediaItems(songs.map(::item), index, position)
        c.prepare()
        if (autoplay) c.play() else c.pause()
    }

    /** Calls [cb] with the current media id whenever it changes, while [owner] is started. */
    fun observeCurrent(ctx: Context, owner: LifecycleOwner, cb: (String?) -> Unit) {
        var p: Player? = null
        val l = object : Player.Listener {
            override fun onMediaItemTransition(m: MediaItem?, reason: Int) = cb(m?.mediaId)
        }
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(o: LifecycleOwner) = whenReady(ctx) { c ->
                if (o.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { p = c; c.addListener(l); cb(c.currentMediaItem?.mediaId) }
            }
            override fun onStop(o: LifecycleOwner) { p?.removeListener(l); p = null }
        })
    }
}
