package app.groove.local

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivitySettingsBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }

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
