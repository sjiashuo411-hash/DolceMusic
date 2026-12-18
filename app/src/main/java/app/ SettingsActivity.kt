package com.example.groovelocal // 请替换为你实际的包名

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import android.content.Context
import android.content.SharedPreferences

class SettingsActivity : AppCompatActivity() {

    private lateinit var switchNightMode: SwitchCompat
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // 初始化 SharedPreferences
        prefs = getSharedPreferences("GrooveSettings", Context.MODE_PRIVATE)
        
        switchNightMode = findViewById(R.id.switch_night_mode)

        // 读取当前设置，默认开启夜间模式 (true)
        val isNightMode = prefs.getBoolean("night_mode_enabled", true)
        switchNightMode.isChecked = isNightMode

        // 监听开关变化
        switchNightMode.setOnCheckedChangeListener { _, isChecked ->
            // 保存设置
            prefs.edit().putBoolean("night_mode_enabled", isChecked).apply()
            
            // 切换夜间模式
            if (isChecked) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
        }
    }
}
