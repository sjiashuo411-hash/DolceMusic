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

    /**
     * 下载地址:国内直连 raw.githubusercontent.com 经常连不上或卡在 0%,
     * 所以先走 jsDelivr 的 GitHub 镜像(几个节点轮流试),最后才试 raw 原地址。
     * 每个地址连接/读取都有超时,一个不行自动换下一个,不会一直卡住不动。
     */
    private val PINK_ZIP_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/sjiashuo411-hash/GrooveLocal@main/plugins/GrooveLocal-theme-pink-plugin.zip",
        "https://fastly.jsdelivr.net/gh/sjiashuo411-hash/GrooveLocal@main/plugins/GrooveLocal-theme-pink-plugin.zip",
        "https://gcore.jsdelivr.net/gh/sjiashuo411-hash/GrooveLocal@main/plugins/GrooveLocal-theme-pink-plugin.zip",
        PINK_ZIP_URL
    )
    private const val PINK_ZIP_SIZE = 4_229_612L  // 插件包大小,服务器没给总长时估算进度用

    /** 后台下载并解压;onProgress 回调 0-100,onDone 回调是否成功(都在主线程) */
    fun downloadPink(c: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        val app = c.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            var ok = false
            val tmp = File(app.cacheDir, "pink_theme.zip")
            for (url in PINK_ZIP_URLS) {
                try {
                    main.post { onProgress(0) }
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8_000; conn.readTimeout = 20_000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", "GrooveLocal")
                    if (conn.responseCode != 200) { conn.disconnect(); continue }
                    val total = conn.contentLength.toLong().takeIf { it > 0 } ?: PINK_ZIP_SIZE
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024); var done = 0L; var n: Int
                            while (input.read(buf).also { n = it } > 0) {
                                out.write(buf, 0, n); done += n
                                val pct = (done * 100 / total).toInt().coerceIn(0, 99)
                                main.post { onProgress(pct) }
                            }
                        }
                    }
                    conn.disconnect()
                    if (tmp.length() < 1_000_000) continue  // 下到的不是完整插件包,换下一个地址
                    // 先解压到临时目录校验,没问题再换成正式目录,解压失败不留残缺文件
                    val staging = File(app.filesDir, "plugins/pink_theme_tmp")
                    staging.deleteRecursively(); staging.mkdirs()
                    ZipInputStream(tmp.inputStream()).use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            val name = File(entry.name).name  // 只取文件名,防路径穿越
                            if (!entry.isDirectory && name.isNotEmpty()) {
                                File(staging, name).outputStream().use { zip.copyTo(it) }
                            }
                            entry = zip.nextEntry
                        }
                    }
                    val valid = File(staging, "theme.json").exists() &&
                        File(staging, "mochi_regular.otf").length() > 100_000 &&
                        File(staging, "mochi_bold.otf").length() > 100_000
                    if (!valid) { staging.deleteRecursively(); continue }
                    val dir = pinkDir(app)
                    dir.deleteRecursively()
                    if (!staging.renameTo(dir)) {
                        staging.copyRecursively(dir, overwrite = true)
                        staging.deleteRecursively()
                    }
                    ok = isPinkInstalled(app)
                    if (ok) break
                } catch (e: Exception) {
                    // 这个地址不行,自动换下一个
                }
            }
            tmp.delete()
            if (ok) {
                Fonts.clearCache()
                main.post { onProgress(100) }
            }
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
