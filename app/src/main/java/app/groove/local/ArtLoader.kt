package app.groove.local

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

    fun load(v: ImageView, s: Song, size: Int = 256, placeholder: Int = R.drawable.ic_missing_album_art) =
        load(v, s.uri, size, placeholder)

    fun load(v: ImageView, item: MediaItem, size: Int = 256, placeholder: Int = R.drawable.ic_missing_album_art) {
        val uri = item.localConfiguration?.uri ?: return
        load(v, uri, size, placeholder)
    }

    fun load(v: ImageView, uri: Uri, size: Int, placeholder: Int) {
        val key = "$uri@$size"
        v.setTag(R.id.art_tag, key)
        cache.get(key)?.let { v.setImageBitmap(it); return }
        if (placeholder != 0) v.setImageResource(placeholder) else v.setImageDrawable(null)
        val app = v.context.applicationContext
        pool.execute {
            val bmp = try { decode(app, uri, size) } catch (e: Exception) { null } ?: return@execute
            cache.put(key, bmp)
            main.post { if (v.getTag(R.id.art_tag) == key) v.setImageBitmap(bmp) }
        }
    }

    // 只读取音频文件内嵌的封面，不读取文件夹里的本地图片
    private fun decode(ctx: Context, uri: Uri, size: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val data = r.embeddedPicture ?: return null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, o)
            var s = 1
            while (o.outWidth / (s * 2) >= size) s *= 2
            return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = s })
        } finally {
            r.release()
        }
    }
}