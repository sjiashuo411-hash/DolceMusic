package com.sjiashuo.dolcemusic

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
import java.util.zip.ZipInputStream

/**
 * 插件:红粉青蛾主题压缩包直接内置在 APK 的 assets 里,不需要联网下载
 * (国内直连 GitHub 经常连不上,镜像也不稳定,内置解压最可靠,也不用挂 VPN)。
 * 在插件页点下载,本地解压到应用内部目录后,主题选择里才出现红粉青蛾;
 * 没解压就没有该选项,删掉插件后该选项消失,可以重新解压。
 */
object Plugins {
    private const val PINK_ASSET = "plugins/DolceMusic-theme-pink-plugin.zip"
    private const val PINK_UNZIPPED_SIZE = 7_021_072L  // 解压后总大小,估算解压进度用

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

    /** 后台把内置压缩包解压安装;onProgress 回调 0-100,onDone 回调是否成功(都在主线程) */
    fun installPink(c: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        val app = c.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            var ok = false
            try {
                main.post { onProgress(0) }
                // 先解压到临时目录校验,没问题再换成正式目录,解压失败不留残缺文件
                val staging = File(app.filesDir, "plugins/pink_theme_tmp")
                staging.deleteRecursively(); staging.mkdirs()
                var done = 0L; var lastPct = -1
                ZipInputStream(app.assets.open(PINK_ASSET)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = File(entry.name).name  // 只取文件名,防路径穿越
                        if (!entry.isDirectory && name.isNotEmpty()) {
                            File(staging, name).outputStream().use { out ->
                                val buf = ByteArray(64 * 1024); var n: Int
                                while (zip.read(buf).also { n = it } > 0) {
                                    out.write(buf, 0, n); done += n
                                    val pct = (done * 100 / PINK_UNZIPPED_SIZE).toInt().coerceIn(0, 99)
                                    if (pct != lastPct) { lastPct = pct; main.post { onProgress(pct) } }
                                }
                            }
                        }
                        entry = zip.nextEntry
                    }
                }
                val valid = File(staging, "theme.json").exists() &&
                    File(staging, "mochi_regular.otf").length() > 100_000 &&
                    File(staging, "mochi_bold.otf").length() > 100_000
                if (valid) {
                    val dir = pinkDir(app)
                    dir.deleteRecursively()
                    if (!staging.renameTo(dir)) {
                        staging.copyRecursively(dir, overwrite = true)
                        staging.deleteRecursively()
                    }
                    ok = isPinkInstalled(app)
                } else {
                    staging.deleteRecursively()
                }
            } catch (e: Exception) {
                ok = false
            }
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
