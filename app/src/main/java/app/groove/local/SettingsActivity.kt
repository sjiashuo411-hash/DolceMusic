package app.groove.local

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivitySettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {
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
                    }
                }
                .show()
        }

        b.switchNight.isChecked = Prefs.isNight(this)   // 默认夜间模式
        b.switchNight.setOnCheckedChangeListener { _, on -> Prefs.setNight(this, on) }  // 切换后 Activity 会自动重建
        b.rowNight.setOnClickListener { b.switchNight.toggle() }
        // 高级:下雪效果 / 换背景
        b.switchSnow.isChecked = Prefs.isSnow(this)
        b.switchSnow.setOnCheckedChangeListener { _, on -> Prefs.setSnow(this, on) }
        b.rowSnow.setOnClickListener { b.switchSnow.toggle() }
        b.rowBg.setOnClickListener { startActivity(Intent(this, BackgroundActivity::class.java)) }
        b.rowAbout.setOnClickListener { startActivity(Intent(this, AboutActivity::class.java)) }
    }
}
