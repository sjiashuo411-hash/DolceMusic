package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.widget.ImageView
import androidx.appcompat.widget.AppCompatImageView
import androidx.media3.common.MediaItem
import java.util.concurrent.Executors

class SquareImageView(c: Context, a: AttributeSet?) : AppCompatImageView(c, a) {
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, w); setMeasuredDimension(measuredWidth, measuredWidth) }
}

object ArtLoader {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(v: ImageView, s: Song, size: Int = 256, placeholder: Int = R.drawable.ic_missing_album_art) {
        val cf = CustomSongs.coverFile(v.context, s.id)
        if (cf.exists()) {
            v.setTag(R.id.art_tag, "custom${s.id}@${cf.lastModified()}")
            pool.execute {
                val bmp = BitmapFactory.decodeFile(cf.path)
                if (bmp != null) main.post { v.setImageBitmap(bmp) }
            }
            return
        }
        load(v, s.uri, size, placeholder)
    }

    /** [fallback]:歌曲没有封面(或读取失败)时显示的图片(播放界面用所选的默认背景);有封面时不会闪现它 */
    fun load(v: ImageView, item: MediaItem, size: Int = 256, placeholder: Int = R.drawable.ic_missing_album_art, fallback: (() -> android.graphics.drawable.Drawable?)? = null) {
        val uri = item.localConfiguration?.uri ?: return
        val id = item.mediaId.toLongOrNull()
        if (id != null) {
            val cf = CustomSongs.coverFile(v.context, id)
            if (cf.exists()) {
                v.setTag(R.id.art_tag, "custom$id@${cf.lastModified()}")
                pool.execute {
                    val bmp = BitmapFactory.decodeFile(cf.path)
                    if (bmp != null) main.post { v.setImageBitmap(bmp) }
                }
                return
            }
        }
        load(v, uri, size, placeholder, fallback)
    }

    fun load(
        v: ImageView, uri: Uri, size: Int, placeholder: Int,
        fallback: (() -> android.graphics.drawable.Drawable?)? = null
    ) {
        val key = "$uri@$size"
        v.setTag(R.id.art_tag, key)
        cache.get(key)?.let { v.setImageBitmap(it); return }
        if (placeholder != 0) v.setImageResource(placeholder) else v.setImageDrawable(null)
        val app = v.context.applicationContext
        pool.execute {
            val bmp = try { cover(app, uri, size) } catch (e: Exception) { null }
            if (bmp == null) {
                if (fallback != null) main.post { if (v.getTag(R.id.art_tag) == key) v.setImageDrawable(fallback()) }
                return@execute
            }
            cache.put(key, bmp)
            main.post { if (v.getTag(R.id.art_tag) == key) v.setImageBitmap(bmp) }
        }
    }

    /**
     * 歌曲封面:只用音频文件自己的内嵌封面。
     * 不读同文件夹的本地图片,也不读媒体库专辑图——
     * 歌曲没有内嵌封面就返回 null,由调用方显示默认封面/默认背景。
     */
    fun cover(ctx: Context, uri: Uri, size: Int): Bitmap? = embedded(ctx, uri, size)

    // 只读取音频文件内嵌的封面
    fun embedded(ctx: Context, uri: Uri, size: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val data = r.embeddedPicture ?: return null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, o)
            var s = 1
            while (o.outWidth / (s * 2) >= size) s *= 2
            return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = s })
        } catch (e: Exception) {
            return null
        } finally {
            r.release()
        }
    }
}
