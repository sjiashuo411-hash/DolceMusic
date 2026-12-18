package app.groove.local

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.AttributeSet
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import androidx.appcompat.widget.AppCompatImageView
import androidx.media3.common.MediaItem
import java.io.File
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
        load(v, s.uri, size, placeholder, albumId = s.albumId)

    /** [fallback]:歌曲没有封面(或读取失败)时显示的图片(播放界面用所选的默认背景);有封面时不会闪现它 */
    fun load(v: ImageView, item: MediaItem, size: Int = 256, placeholder: Int = R.drawable.ic_missing_album_art, fallback: (() -> android.graphics.drawable.Drawable?)? = null) {
        val uri = item.localConfiguration?.uri ?: return
        val albumId = item.mediaMetadata.extras?.getLong("albumId", -1L) ?: -1L
        load(v, uri, size, placeholder, fallback, albumId)
    }

    fun load(
        v: ImageView, uri: Uri, size: Int, placeholder: Int,
        fallback: (() -> android.graphics.drawable.Drawable?)? = null, albumId: Long = -1L
    ) {
        val key = "$uri@$size"
        v.setTag(R.id.art_tag, key)
        cache.get(key)?.let { v.setImageBitmap(it); return }
        if (placeholder != 0) v.setImageResource(placeholder) else v.setImageDrawable(null)
        val app = v.context.applicationContext
        pool.execute {
            val bmp = try { cover(app, uri, size, albumId) } catch (e: Exception) { null }
            if (bmp == null) {
                if (fallback != null) main.post { if (v.getTag(R.id.art_tag) == key) v.setImageDrawable(fallback()) }
                return@execute
            }
            cache.put(key, bmp)
            main.post { if (v.getTag(R.id.art_tag) == key) v.setImageBitmap(bmp) }
        }
    }

    /**
     * 歌曲封面,依次尝试:
     * 1. 音频文件内嵌封面;
     * 2. 系统媒体库里的专辑封面(有些歌曲封面只在媒体库里,文件本身没有内嵌);
     * 3. 与歌曲同文件夹的同名图片 / cover.jpg / folder.jpg 等(需要能读到文件路径时)。
     * 都没有才返回 null,由调用方显示默认背景/默认封面。
     */
    fun cover(ctx: Context, uri: Uri, size: Int, albumId: Long = -1L): Bitmap? {
        embedded(ctx, uri, size)?.let { return it }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                return ctx.contentResolver.loadThumbnail(uri, Size(size, size), null)
            } catch (e: Exception) { /* 没有专辑封面时这里会抛异常,继续往下找 */ }
        }
        if (albumId > 0) {
            try {
                val artUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), albumId
                )
                ctx.contentResolver.openInputStream(artUri)?.use { s ->
                    BitmapFactory.decodeStream(s)?.let { return it }
                }
            } catch (e: Exception) { /* 同上 */ }
        }
        return siblingImage(ctx, uri, size)
    }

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
        } finally {
            r.release()
        }
    }

    /** 歌曲所在文件夹里的封面图片(同名图片优先,其次常见的 cover/folder/album) */
    private fun siblingImage(ctx: Context, uri: Uri, size: Int): Bitmap? {
        val path = try {
            ctx.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) { null } ?: return null
        val songFile = File(path)
        val dir = songFile.parentFile ?: return null
        val base = songFile.nameWithoutExtension
        val names = listOf(
            "$base.jpg", "$base.png", "$base.jpeg", "$base.webp",
            "cover.jpg", "cover.png", "folder.jpg", "folder.png", "album.jpg", "album.png"
        )
        for (name in names) {
            val f = File(dir, name)
            if (!f.isFile) continue
            val bmp = try {
                Backgrounds.decodeSampled({ f.inputStream() }, size.coerceAtLeast(256))
            } catch (e: Exception) { null }
            if (bmp != null) return bmp
        }
        return null
    }
}
