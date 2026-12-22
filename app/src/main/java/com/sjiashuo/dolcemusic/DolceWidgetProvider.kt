package com.sjiashuo.dolcemusic

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.widget.RemoteViews

/**
 * 2x2 桌面小组件:圆角封面、歌名、艺术家、播放/暂停、上一首、下一首。
 * 显示的是上次播放的歌曲(和底部播放条恢复的是同一首),
 * 点播放可从上次进度继续,点小组件本体打开应用。
 * 右上角标志和整体配色跟随夜间模式:夜间白标志深底,白天黑标志浅底。
 */
class DolceWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY, ACTION_PREV, ACTION_NEXT -> {
                // 连接播放服务/加载音乐库是异步的,先保住进程几秒
                val pending = goAsync()
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ pending.finish() }, 4000)
                PlayerConnection.whenReady(context) { c ->
                    if (c.mediaItemCount == 0) PlayerConnection.restoreLast(context, autoplay = true)
                    else when (intent.action) {
                        ACTION_NEXT -> { c.seekToNext(); c.play() }
                        ACTION_PREV -> { c.seekToPrevious(); c.play() }
                        else -> if (c.isPlaying) c.pause() else c.play()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_PLAY = "com.sjiashuo.dolcemusic.WIDGET_PLAY"
        const val ACTION_PREV = "com.sjiashuo.dolcemusic.WIDGET_PREV"
        const val ACTION_NEXT = "com.sjiashuo.dolcemusic.WIDGET_NEXT"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DolceWidgetProvider::class.java))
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
                val uri = sp.getString("last_uri", null)
                val night = Prefs.isNight(app)
                val pink = Prefs.isPink(app)

                val views = RemoteViews(app.packageName, R.layout.widget_dolce)
                val res = Prefs.localizedContext(app)
                views.setTextViewText(R.id.widgetTitle, title ?: res.getString(R.string.app_name))
                views.setTextViewText(R.id.widgetArtist, artist ?: res.getString(R.string.widget_no_song))

                // 配色跟随夜间模式:夜间深底白字白标志,白天浅底黑字黑标志
                views.setInt(
                    R.id.widgetRoot, "setBackgroundResource",
                    when { pink -> R.drawable.widget_bg_pink; night -> R.drawable.widget_bg; else -> R.drawable.widget_bg_light }
                )
                views.setInt(
                    R.id.widgetPlay, "setBackgroundResource",
                    when { pink -> R.drawable.widget_button_bg_pink; night -> R.drawable.widget_button_bg; else -> R.drawable.widget_button_bg_light }
                )
                views.setInt(
                    R.id.widgetPill, "setBackgroundResource",
                    when { pink -> R.drawable.widget_button_bg_pink; night -> R.drawable.widget_button_bg; else -> R.drawable.widget_button_bg_light }
                )
                views.setTextColor(R.id.widgetTitle, when { pink -> 0xFF33272A.toInt(); night -> 0xFFFFFFFF.toInt(); else -> 0xFF111111.toInt() })
                views.setTextColor(R.id.widgetArtist, when { pink -> 0x99574143.toInt(); night -> 0x99FFFFFF.toInt(); else -> 0x99000000.toInt() })
                views.setImageViewResource(
                    R.id.widgetLogo,
                    if (night) R.drawable.widget_logo_white else R.drawable.widget_logo_black
                )
                views.setImageViewResource(
                    R.id.widgetPlay,
                    when {
                        playing && night -> R.drawable.pause_light
                        playing -> R.drawable.pause_dark
                        night -> R.drawable.play_light
                        else -> R.drawable.play_dark
                    }
                )
                views.setImageViewResource(
                    R.id.widgetPrev,
                    if (night) R.drawable.previous_light else R.drawable.previous_dark
                )
                views.setImageViewResource(
                    R.id.widgetNext,
                    if (night) R.drawable.skip_light else R.drawable.skip_dark
                )

                val art = if (uri != null) {
                    try { ArtLoader.cover(app, Uri.parse(uri), 256) } catch (e: Exception) { null }
                } else null
                val cover = art ?: BitmapFactory.decodeResource(
                    app.resources, R.drawable.default_notification_art
                )
                if (cover != null) {
                    // 缩到 256 以内并切成圆角再传给桌面,避免图片太大导致小组件更新失败
                    views.setImageViewBitmap(R.id.widgetArt, rounded(scaleDown(cover, 256)))
                } else views.setImageViewResource(R.id.widgetArt, R.drawable.default_notification_art)

                val open = PendingIntent.getActivity(
                    app, 0,
                    Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widgetRoot, open)
                views.setOnClickPendingIntent(R.id.widgetPlay, actionIntent(app, ACTION_PLAY, 1))
                views.setOnClickPendingIntent(R.id.widgetPrev, actionIntent(app, ACTION_PREV, 3))
                views.setOnClickPendingIntent(R.id.widgetNext, actionIntent(app, ACTION_NEXT, 2))

                manager.updateAppWidget(id, views)
              } catch (e: Exception) {
                // 更新失败就保持桌面上的初始布局,不要让进程崩掉
              }
            }.start()
        }

        private fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
            if (bmp.width <= maxSide && bmp.height <= maxSide) return bmp
            val ratio = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
            return Bitmap.createScaledBitmap(
                bmp, (bmp.width * ratio).toInt().coerceAtLeast(1),
                (bmp.height * ratio).toInt().coerceAtLeast(1), true
            )
        }

        /** 把封面切成圆角(半径约为边长的 18%,稍微圆润一点) */
        private fun rounded(src: Bitmap): Bitmap {
            val size = minOf(src.width, src.height)
            val square = if (src.width == src.height) src
                else Bitmap.createBitmap(src, (src.width - size) / 2, (src.height - size) / 2, size, size)
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val radius = size * 0.18f
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(square, 0f, 0f, paint)
            return out
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, requestCode,
                Intent(context, DolceWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
