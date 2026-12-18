package app.groove.local

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

/**
 * 2x2 桌面小组件:封面、歌名、艺术家、喜欢、播放/暂停、下一首。
 * 显示的是上次播放的歌曲(和底部播放条恢复的是同一首),
 * 点播放可从上次进度继续,点小组件本体打开应用。
 */
class GrooveWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY, ACTION_NEXT -> {
                // 连接播放服务/加载音乐库是异步的,先保住进程几秒
                val pending = goAsync()
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ pending.finish() }, 4000)
                PlayerConnection.whenReady(context) { c ->
                    if (c.mediaItemCount == 0) PlayerConnection.restoreLast(context, autoplay = true)
                    else if (intent.action == ACTION_NEXT) { c.seekToNext(); c.play() }
                    else if (c.isPlaying) c.pause() else c.play()
                }
            }
            ACTION_FAVORITE -> {
                val id = Prefs.sp(context).getLong("last_song_id", -1L)
                if (id > 0) Prefs.toggleFavorite(context, id)
                updateAll(context)
            }
        }
    }

    companion object {
        const val ACTION_PLAY = "app.groove.local.WIDGET_PLAY"
        const val ACTION_NEXT = "app.groove.local.WIDGET_NEXT"
        const val ACTION_FAVORITE = "app.groove.local.WIDGET_FAVORITE"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, GrooveWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            val app = context.applicationContext
            // 封面解码放后台线程,避免卡住桌面
            Thread {
              try {
                val sp = Prefs.sp(app)
                val title = sp.getString("last_title", null)
                val artist = sp.getString("last_artist", null)
                val playing = sp.getBoolean("last_playing", false)
                val songId = sp.getLong("last_song_id", -1L)
                val uri = sp.getString("last_uri", null)

                val views = RemoteViews(app.packageName, R.layout.widget_groove)
                val res = Prefs.localizedContext(app)
                views.setTextViewText(R.id.widgetTitle, title ?: res.getString(R.string.app_name))
                views.setTextViewText(R.id.widgetArtist, artist ?: res.getString(R.string.widget_no_song))
                views.setImageViewResource(
                    R.id.widgetPlay,
                    if (playing) R.drawable.pause_light else R.drawable.play_light
                )
                views.setImageViewResource(
                    R.id.widgetFavorite,
                    if (songId > 0 && Prefs.isFavorite(app, songId)) R.drawable.widget_favorite
                    else R.drawable.widget_favorite_border
                )
                val art = if (uri != null) {
                    try { ArtLoader.embedded(app, Uri.parse(uri), 256) } catch (e: Exception) { null }
                } else null
                if (art != null) {
                    // 缩到 256 以内再传给桌面,避免图片太大导致小组件更新失败
                    val scaled = if (art.width > 256 || art.height > 256) {
                        val ratio = 256f / maxOf(art.width, art.height)
                        android.graphics.Bitmap.createScaledBitmap(
                            art, (art.width * ratio).toInt().coerceAtLeast(1),
                            (art.height * ratio).toInt().coerceAtLeast(1), true
                        )
                    } else art
                    views.setImageViewBitmap(R.id.widgetArt, scaled)
                } else views.setImageViewResource(R.id.widgetArt, R.drawable.default_notification_art)

                val open = PendingIntent.getActivity(
                    app, 0,
                    Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widgetRoot, open)
                views.setOnClickPendingIntent(R.id.widgetPlay, actionIntent(app, ACTION_PLAY, 1))
                views.setOnClickPendingIntent(R.id.widgetNext, actionIntent(app, ACTION_NEXT, 2))
                views.setOnClickPendingIntent(R.id.widgetFavorite, actionIntent(app, ACTION_FAVORITE, 3))

                manager.updateAppWidget(id, views)
              } catch (e: Exception) {
                // 更新失败就保持桌面上的初始布局,不要让进程崩掉
              }
            }.start()
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, requestCode,
                Intent(context, GrooveWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
