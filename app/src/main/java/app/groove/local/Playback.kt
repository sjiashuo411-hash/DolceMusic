package app.groove.local

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        EqEngine.attach(this, player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { EqEngine.attach(this@PlaybackService, audioSessionId) }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, NowPlayingActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setBitmapLoader(GrooveBitmapLoader(this)).build()
    }

    override fun onGetSession(info: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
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
        .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album).setArtworkUri(GrooveBitmapLoader.artUri(s.uri))
            .setExtras(Bundle().apply { putLong("albumId", s.albumId) }).build()).build()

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
