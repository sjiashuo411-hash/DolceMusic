package com.sjiashuo.dolcemusic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import com.sjiashuo.dolcemusic.databinding.ActivitySettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : BaseActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivitySettingsBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }

        // 通用:语言(默认跟随手机,可选中文/English/한국어/日本語/हिन्दी)
        val languageTags = listOf("system", "zh-CN", "en", "ko", "ja", "hi")
        val languageNames = listOf(
            getString(R.string.language_system), "中文", "English", "한국어", "日本語", "हिन्दी"
        )
        fun refreshLanguage() {
            val i = languageTags.indexOf(Prefs.language(this)).coerceAtLeast(0)
            b.languageValue.text = languageNames[i]
        }
        refreshLanguage()
        b.rowLanguage.setOnClickListener {
            val checked = languageTags.indexOf(Prefs.language(this)).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.language)
                .setSingleChoiceItems(languageNames.toTypedArray(), checked) { dialog, which ->
                    dialog.dismiss()
                    if (languageTags[which] != Prefs.language(this)) {
                        // 切换后整个应用(含均衡器)会按所选语言重建
                        Prefs.setLanguage(this, languageTags[which])
                        DolceWidgetProvider.updateAll(this)
                        recreate()
                    }
                }
                .show().also { Fonts.applyDialog(it) }
        }

        // 外观:主题选择(白色回忆/夜黑风高/跟随系统,默认夜黑风高;红粉青蛾下载插件后才出现)
        fun themeTags() = if (Plugins.isPinkInstalled(this))
            listOf("white", "dark", "system", "pink") else listOf("white", "dark", "system")
        fun themeNames() = themeTags().map {
            getString(when (it) {
                "white" -> R.string.theme_white
                "dark" -> R.string.theme_dark
                "system" -> R.string.theme_system
                else -> R.string.theme_pink
            })
        }
        fun refreshTheme() {
            val i = themeTags().indexOf(Prefs.effectiveTheme(this)).coerceAtLeast(0)
            b.themeValue.text = themeNames()[i]
        }
        refreshTheme()
        b.rowTheme.setOnClickListener {
            val themeTags = themeTags(); val themeNames = themeNames()
            val checked = themeTags.indexOf(Prefs.effectiveTheme(this)).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.theme_select)
                .setSingleChoiceItems(themeNames.toTypedArray(), checked) { dialog, which ->
                    dialog.dismiss()
                    if (themeTags[which] != Prefs.effectiveTheme(this)) {
                        Prefs.setTheme(this, themeTags[which])
                        DolceWidgetProvider.updateAll(this)  // 小组件配色跟随主题
                        recreate()  // 红粉青蛾要套粉色主题,白/黑/跟随系统也要重建才生效
                    }
                }
                .show().also { Fonts.applyDialog(it) }
        }
        // 外观:莫奈取色(按壁纸颜色调整;安卓太老禁止开关)
        if (Prefs.monetSupported()) {
            b.switchMonet.isChecked = Prefs.isMonet(this)
            b.switchMonet.setOnCheckedChangeListener { _, on ->
                Prefs.setMonet(this, on)
                DolceWidgetProvider.updateAll(this)
                recreate()
            }
            b.rowMonet.setOnClickListener { b.switchMonet.toggle() }
        } else {
            b.switchMonet.isEnabled = false
            b.switchMonet.isChecked = false
            b.monetDesc.text = getString(R.string.monet_unsupported)
            b.rowMonet.alpha = 0.45f
        }
        // 外观:播放器界面 简洁 / 常见
        fun refreshPlayerUi() {
            b.playerUiValue.text = getString(
                if (Prefs.playerUi(this) == "common") R.string.player_ui_common else R.string.player_ui_simple)
        }
        refreshPlayerUi()
        b.rowPlayerUi.setOnClickListener {
            val names = arrayOf(getString(R.string.player_ui_simple), getString(R.string.player_ui_common))
            val checked = if (Prefs.playerUi(this) == "common") 1 else 0
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.player_ui)
                .setSingleChoiceItems(names, checked) { dialog, which ->
                    dialog.dismiss()
                    Prefs.setPlayerUi(this, if (which == 1) "common" else "simple")
                    refreshPlayerUi()
                }
                .show().also { Fonts.applyDialog(it) }
        }
        // 高级:下雪效果 / 换背景
        b.switchSnow.isChecked = Prefs.isSnow(this)
        b.switchSnow.setOnCheckedChangeListener { _, on -> Prefs.setSnow(this, on) }
        b.rowSnow.setOnClickListener { b.switchSnow.toggle() }
        // 高级:歌词(打开后自动读与歌曲同名的 .lrc;读同文件夹文件需要所有文件访问权限)
        b.switchLyrics.isChecked = Prefs.isLyrics(this)
        b.switchLyrics.setOnCheckedChangeListener { _, on ->
            Prefs.setLyrics(this, on)
            if (on && Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.lyrics_permission_title)
                    .setMessage(R.string.lyrics_permission_desc)
                    .setPositiveButton(R.string.lyrics_permission_go) { _, _ ->
                        try {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        } catch (e: Exception) {
                            try {
                                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                            } catch (e2: Exception) { /* 打不开设置页就不管,歌词仍会尽量从媒体库读 */ }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show().also { Fonts.applyDialog(it) }
            }
        }
        b.rowLyrics.setOnClickListener { b.switchLyrics.toggle() }
        // 高级:音频可视化(播放界面右滑切换到可视化加歌词;分析播放器自身音频,不需要麦克风权限)
        b.switchVisualizer.isChecked = Prefs.isVisualizer(this)
        b.switchVisualizer.setOnCheckedChangeListener { _, on -> Prefs.setVisualizer(this, on) }
        b.rowVisualizer.setOnClickListener { b.switchVisualizer.toggle() }
        b.rowBg.setOnClickListener { startActivity(Intent(this, BackgroundActivity::class.java)) }
        // 高级:始终显示背景图(打开后不显示歌曲封面背景)
        b.switchBgAlways.isChecked = Prefs.isBgAlways(this)
        b.switchBgAlways.setOnCheckedChangeListener { _, on -> Prefs.setBgAlways(this, on) }
        b.rowBgAlways.setOnClickListener { b.switchBgAlways.toggle() }
        // 高级:背景图模糊(按封面颜色模糊压暗,歌词用封面主色突出)
        b.switchBgBlur.isChecked = Prefs.isBgBlur(this)
        b.switchBgBlur.setOnCheckedChangeListener { _, on -> Prefs.setBgBlur(this, on) }
        b.rowBgBlur.setOnClickListener { b.switchBgBlur.toggle() }
        // 高级:保持屏幕常亮(听歌时不熄屏,备注烧屏/耗电)
        b.switchKeepScreenOn.isChecked = Prefs.isKeepScreenOn(this)
        b.switchKeepScreenOn.setOnCheckedChangeListener { _, on -> Prefs.setKeepScreenOn(this, on) }
        b.rowKeepScreenOn.setOnClickListener { b.switchKeepScreenOn.toggle() }
        // 高级:关闭电池优化(点击跳转系统应用限制,选无限制/禁止杀后台)
        b.rowBattery.setOnClickListener { Battery.openSettings(this) }
        refreshBatteryStatus()
        b.rowScan.setOnClickListener { startActivity(Intent(this, ScanActivity::class.java)) }
        b.rowPlugins.setOnClickListener { startActivity(Intent(this, PluginActivity::class.java)) }
        b.rowDonate.setOnClickListener { startActivity(Intent(this, DonateActivity::class.java)) }
        b.rowBugFeedback.setOnClickListener { sendBugFeedback() }
        b.rowAbout.setOnClickListener { startActivity(Intent(this, AboutActivity::class.java)) }
    }

    /** BUG 反馈:打开邮件应用,收件人/主题/机型与软件信息都预先填好,用户写完问题点发送即可 */
    @Suppress("DEPRECATION")
    private fun sendBugFeedback() {
        val email = "sjiashuo411@163.com"
        val info = try { packageManager.getPackageInfo(packageName, 0) } catch (e: Exception) { null }
        val versionName = info?.versionName ?: "1.1"
        val versionCode = info?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() }
        val body = buildString {
            append(getString(R.string.bug_feedback_prompt))
            append("\n\n\n---\n")
            append(getString(R.string.bug_feedback_device_info))
            append("\n机型 Model: ${Build.MANUFACTURER} ${Build.MODEL}")
            append("\n设备 Device: ${Build.DEVICE} (${Build.PRODUCT})")
            append("\n系统 System: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            append("\n系统版本 Build: ${Build.DISPLAY}")
            append("\n软件 App: Dolce Music $versionName ($versionCode)")
            append("\n包名 Package: $packageName")
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.bug_feedback_subject, versionName))
            putExtra(Intent.EXTRA_TEXT, body)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // 没有邮件应用时把邮箱亮出来,可一键复制,自己用别的邮箱发
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bug_feedback_no_mail)
                .setMessage(email)
                .setPositiveButton(R.string.bug_feedback_copy_email) { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("email", email))
                    Toast.makeText(this, R.string.bug_feedback_email_copied, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.cancel, null)
                .show().also { Fonts.applyDialog(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshBatteryStatus()
        // 从插件页下载回来后,主题选择里要立刻出现红粉青蛾
        val v = findViewById<android.widget.TextView>(R.id.themeValue)
        v?.text = getString(when (Prefs.effectiveTheme(this)) {
            "white" -> R.string.theme_white
            "system" -> R.string.theme_system
            "pink" -> R.string.theme_pink
            else -> R.string.theme_dark
        })
    }

    private fun refreshBatteryStatus() {
        findViewById<android.widget.TextView>(R.id.batteryStatus)?.text = getString(
            if (Battery.isIgnoring(this)) R.string.battery_done else R.string.battery_not_done
        )
    }
}
