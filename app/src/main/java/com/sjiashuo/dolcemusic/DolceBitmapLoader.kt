package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.BitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * 通知栏 / 锁屏媒体卡片的封面加载器:
 * 歌曲有内嵌封面就用内嵌封面,没有就用默认封面(default_notification_art)。
 */
@OptIn(UnstableApi::class)
class DolceBitmapLoader(ctx: Context) : BitmapLoader {
    private val app = ctx.applicationContext
    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String) = true

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = executor.submit(Callable<Bitmap> {
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: fallback()
    })

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = executor.submit(Callable<Bitmap> {
        val song = uri.getQueryParameter("src")?.let { Uri.parse(it) }
        val art = if (song != null) try { ArtLoader.cover(app, song, 512) } catch (e: Exception) { null } else null
        art ?: fallback()
    })

    private fun fallback(): Bitmap = BitmapFactory.decodeResource(app.resources, R.drawable.default_notification_art)

    companion object {
        /** 把歌曲 uri 包装成 artworkUri,由 [loadBitmap] 按需解析 */
        fun artUri(song: Uri): Uri = Uri.Builder().scheme("dolceart").authority("song").appendQueryParameter("src", song.toString()).build()
    }
}
