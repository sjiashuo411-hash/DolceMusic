package app.groove.local

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * 插件:红粉青蛾主题单独打包成压缩包放在仓库 plugins/ 里,不占 APK 体积。
 * 在插件页下载并解压到应用内部目录后,主题选择里才出现红粉青蛾;没下载就没有该选项。
 */
object Plugins {
    const val PINK_ZIP_URL =
        "https://raw.githubusercontent.com/sjiashuo411-hash/GrooveLocal/main/plugins/GrooveLocal-theme-pink-plugin.zip"

    fun pinkDir(c: Context) = File(c.filesDir, "plugins/pink_theme")

    fun isPinkInstalled(c: Context): Boolean {
        val d = pinkDir(c)
        return File(d, "theme.json").exists() &&
            File(d, "mochi_regular.otf").length() > 100_000 &&
            File(d, "mochi_bold.otf").length() > 100_000
    }

    fun deletePink(c: Context) {
        pinkDir(c).deleteRecursively()
        Fonts.clearCache()
    }

    /** 后台下载并解压;onProgress 回调 0-100,onDone 回调是否成功(都在主线程) */
    fun downloadPink(c: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        val app = c.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            var ok = false
            try {
                val conn = URL(PINK_ZIP_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000; conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "GrooveLocal")
                if (conn.responseCode != 200) throw Exception("HTTP " + conn.responseCode)
                val total = conn.contentLength.toLong()
                val tmp = File(app.cacheDir, "pink_theme.zip")
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var n: Int
                        while (input.read(buf).also { n = it } > 0) {
                            out.write(buf, 0, n); done += n
                            if (total > 0) main.post { onProgress((done * 100 / total).toInt()) }
                        }
                    }
                }
                val dir = pinkDir(app)
                dir.deleteRecursively(); dir.mkdirs()
                ZipInputStream(tmp.inputStream()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = File(entry.name).name  // 只取文件名,防路径穿越
                        if (!entry.isDirectory && name.isNotEmpty()) {
                            File(dir, name).outputStream().use { zip.copyTo(it) }
                        }
                        entry = zip.nextEntry
                    }
                }
                tmp.delete()
                ok = isPinkInstalled(app)
                if (!ok) dir.deleteRecursively()
            } catch (e: Exception) {
                ok = false
            }
            if (ok) Fonts.clearCache()
            main.post { onDone(ok) }
        }.start()
    }
}

/**
 * 红粉青蛾字体:下载的 Mochi Mono(标题粗体,其他细体)。
 * 布局里标题/分区/标签用的是 roboto_medium 占位,据此判断该用粗体还是细体。
 */
object Fonts {
    private var regular: Typeface? = null
    private var bold: Typeface? = null

    fun clearCache() { regular = null; bold = null }

    fun regular(c: Context): Typeface? {
        if (regular == null) regular = try {
            Typeface.createFromFile(File(Plugins.pinkDir(c), "mochi_regular.otf"))
        } catch (e: Exception) { null }
        return regular
    }

    fun bold(c: Context): Typeface? {
        if (bold == null) bold = try {
            Typeface.createFromFile(File(Plugins.pinkDir(c), "mochi_bold.otf"))
        } catch (e: Exception) { null }
        return bold
    }

    fun apply(root: View) {
        if (!Prefs.isPink(root.context)) return
        val reg = regular(root.context) ?: return
        val bld = bold(root.context) ?: reg
        applyTo(root, reg, bld)
    }

    fun applyDialog(dialog: Dialog) {
        dialog.window?.decorView?.let { apply(it) }
    }

    private fun applyTo(v: View, reg: Typeface, bld: Typeface) {
        if (v is TextView) {
            val tagged = v.getTag(R.id.font_bold_tag) as? Boolean
            val isBold = tagged ?: run {
                val tf = v.typeface
                val medium = ResourcesCompat.getFont(v.context, R.font.roboto_medium)
                var parentBold = false
                var parent = v.parent
                while (parent is View) {
                    val n = parent.javaClass.name
                    if (n.contains("TabView") || n.contains("Toolbar")) { parentBold = true; break }
                    parent = (parent as View).parent
                }
                v.tag == "font_bold" || parentBold ||
                    (tf != null && (tf.style and Typeface.BOLD) != 0) || tf == medium
            }
            if (tagged == null) v.setTag(R.id.font_bold_tag, isBold)
            val target = if (isBold) bld else reg
            if (v.typeface != target) v.typeface = target
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) applyTo(v.getChildAt(i), reg, bld)
        }
    }
}
