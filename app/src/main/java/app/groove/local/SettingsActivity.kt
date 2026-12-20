package app.groove.local

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import app.groove.local.databinding.ActivitySettingsBinding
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
            val i = languageTags.indexOf(Prefs.language()).coerceAtLeast(0)
            b.languageValue.text = languageNames[i]
        }
        refreshLanguage()
        b.rowLanguage.setOnClickListener {
            val checked = languageTags.indexOf(Prefs.language()).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.language)
                .setSingleChoiceItems(languageNames.toTypedArray(), checked) { dialog, which ->
                    dialog.dismiss()
                    if (languageTags[which] != Prefs.language()) {
                        // 切换后整个应用(含均衡器)会按所选语言重建
                        Prefs.setLanguage(languageTags[which])
                        GrooveWidgetProvider.updateAll(this)
                    }
                }
                .show()
        }

        // 外观:主题选择(白色回忆/夜黑风高/跟随系统/红粉青蛾,默认夜黑风高)
        val themeTags = listOf("white", "dark", "system", "pink")
        val themeNames = listOf(
            getString(R.string.theme_white), getString(R.string.theme_dark),
            getString(R.string.theme_system), getString(R.string.theme_pink)
        )
        fun refreshTheme() {
            val i = themeTags.indexOf(Prefs.theme(this)).coerceAtLeast(0)
            b.themeValue.text = themeNames[i]
        }
        refreshTheme()
        b.rowTheme.setOnClickListener {
            val checked = themeTags.indexOf(Prefs.theme(this)).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.theme_select)
                .setSingleChoiceItems(themeNames.toTypedArray(), checked) { dialog, which ->
                    dialog.dismiss()
                    if (themeTags[which] != Prefs.theme(this)) {
                        Prefs.setTheme(this, themeTags[which])
                        GrooveWidgetProvider.updateAll(this)  // 小组件配色跟随主题
                        recreate()  // 红粉青蛾要套粉色主题,白/黑/跟随系统也要重建才生效
                    }
                }
                .show()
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
                    .show()
            }
        }
        b.rowLyrics.setOnClickListener { b.switchLyrics.toggle() }
        b.rowBg.setOnClickListener { startActivity(Intent(this, BackgroundActivity::class.java)) }
        // 高级:始终显示背景图(打开后不显示歌曲封面背景)
        b.switchBgAlways.isChecked = Prefs.isBgAlways(this)
        b.switchBgAlways.setOnCheckedChangeListener { _, on -> Prefs.setBgAlways(this, on) }
        b.rowBgAlways.setOnClickListener { b.switchBgAlways.toggle() }
        // 高级:背景图模糊(按封面颜色模糊压暗,歌词用封面主色突出)
        b.switchBgBlur.isChecked = Prefs.isBgBlur(this)
        b.switchBgBlur.setOnCheckedChangeListener { _, on -> Prefs.setBgBlur(this, on) }
        b.rowBgBlur.setOnClickListener { b.switchBgBlur.toggle() }
        b.rowScan.setOnClickListener { startActivity(Intent(this, ScanActivity::class.java)) }
        b.rowDonate.setOnClickListener { startActivity(Intent(this, DonateActivity::class.java)) }
        b.rowFeedback.setOnClickListener { startActivity(Intent(this, FeedbackActivity::class.java)) }
        b.rowAbout.setOnClickListener { startActivity(Intent(this, AboutActivity::class.java)) }
    }
}
