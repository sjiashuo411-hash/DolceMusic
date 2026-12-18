package app.groove.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max

/** 播放器背景图:内置背景 + 用户从相册添加的自定义图片 */
object Backgrounds {
    /**
     * 内置背景:麦田、SCP Eve
     * 星空图 default_cover 没有提交到仓库,先去掉;
     * 把图片放到 res/drawable-nodpi/default_cover.jpg 后,
     * 可把 R.drawable.default_cover 加回数组最前面。
     */
    val builtin = intArrayOf(R.drawable.bg_wheat, R.drawable.bg_scp_eve)

    private var cacheKey: String? = null
    private var cacheBmp: Bitmap? = null

    fun dir(c: Context) = File(c.filesDir, "bg").apply { mkdirs() }
    fun customs(c: Context): List<File> = dir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: emptyList()
    fun keyOf(f: File) = "custom:" + f.name

    fun selected(c: Context): String = Prefs.sp(c).getString("bg_sel", "builtin:0") ?: "builtin:0"
    fun select(c: Context, key: String) { Prefs.sp(c).edit().putString("bg_sel", key).apply(); cacheKey = null }

    /** 为 true 时播放界面始终显示所选背景(忽略歌曲封面);为 false 时仅在歌曲没有封面时显示 */
    fun always(c: Context) = Prefs.sp(c).getBoolean("bg_always", false)
    fun setAlways(c: Context, v: Boolean) { Prefs.sp(c).edit().putBoolean("bg_always", v).apply() }

    fun bitmap(c: Context): Bitmap? {
        val key = selected(c)
        if (key == cacheKey) cacheBmp?.let { return it }
        val bmp = load(c, key) ?: load(c, "builtin:0")
        cacheKey = key; cacheBmp = bmp
        return bmp
    }

    fun drawable(c: Context): Drawable? = bitmap(c)?.let { BitmapDrawable(c.resources, it) }

    private fun load(c: Context, key: String): Bitmap? = try {
        if (key.startsWith("custom:")) {
            val f = File(dir(c), key.removePrefix("custom:"))
            if (f.exists()) decodeSampled({ FileInputStream(f) }, 2048) else null
        } else {
            val i = (key.removePrefix("builtin:").toIntOrNull() ?: 0).coerceIn(0, builtin.size - 1)
            decodeSampled({ c.resources.openRawResource(builtin[i]) }, 2048)
        }
    } catch (e: Throwable) { null }

    fun delete(c: Context, f: File) { f.delete(); cacheKey = null }

    /** 从相册选的图片:缩小到长边 2048 以内,存到应用私有目录(之后不再依赖相册权限) */
    fun addCustom(c: Context, uri: Uri): File? {
        return try {
            var bmp = decodeSampled({ c.contentResolver.openInputStream(uri) }, 2048) ?: return null
            val rot = exifRotation(c, uri)
            if (rot != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
            val side = max(bmp.width, bmp.height)
            if (side > 2048) { val k = 2048f / side; bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true) }
            val f = File(dir(c), "bg_${System.currentTimeMillis()}.jpg")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            f
        } catch (e: Throwable) { null }
    }

    fun decodeSampled(open: () -> InputStream?, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        var s = 1
        while (max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
        return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
    }

    private fun exifRotation(c: Context, uri: Uri): Int {
        if (Build.VERSION.SDK_INT < 24) return 0
        return try {
            c.contentResolver.openInputStream(uri)?.use { s ->
                when (android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Throwable) { 0 }
    }
}
