package com.sjiashuo.dolcemusic

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.sjiashuo.dolcemusic.databinding.ActivityPluginBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** 插件页:照参考图,左边图片,中间插件名字和介绍,右边下载;背景跟随主题 */
class PluginActivity : BaseActivity() {
    private lateinit var b: ActivityPluginBinding
    private var downloading = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityPluginBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        refresh()
        // 哔哩缓存音频提取:按钮导向 GitHub 仓库
        b.biliButton.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/sjiashuo411-hash/biliCAE-")))
            } catch (e: Exception) {
                Toast.makeText(this, "https://github.com/sjiashuo411-hash/biliCAE-", Toast.LENGTH_LONG).show()
            }
        }
        b.downloadButton.setOnClickListener {
            if (downloading) return@setOnClickListener
            if (Plugins.isPinkInstalled(this)) {
                // 已安装:点按钮可删除插件,删掉后主题选择里就没有红粉青蛾了
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.plugin_delete_title)
                    .setMessage(R.string.plugin_delete_desc)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        val wasPink = Prefs.theme(this) == "pink"
                        Plugins.deletePink(this)
                        if (wasPink) Prefs.setTheme(this, "dark")
                        DolceWidgetProvider.updateAll(this)
                        refresh()
                        if (wasPink) recreate()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show().also { Fonts.applyDialog(it) }
                return@setOnClickListener
            }
            downloading = true
            b.downloadButton.isEnabled = false
            b.downloadButton.text = getString(R.string.downloading, 0)
            Plugins.installPink(this,
                onProgress = { p -> if (!isDestroyed) b.downloadButton.text = getString(R.string.downloading, p) },
                onDone = { ok ->
                    if (isDestroyed) return@installPink
                    downloading = false
                    b.downloadButton.isEnabled = true
                    Toast.makeText(
                        this,
                        if (ok) R.string.plugin_installed_toast else R.string.download_failed,
                        Toast.LENGTH_LONG
                    ).show()
                    refresh()
                })
        }
    }

    private fun refresh() {
        val installed = Plugins.isPinkInstalled(this)
        b.downloadButton.text = getString(if (installed) R.string.downloaded else R.string.download)
        b.pluginStatus.text = getString(
            if (installed) R.string.plugin_status_installed else R.string.plugin_status_size
        )
    }
}
