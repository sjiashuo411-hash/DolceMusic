package com.sjiashuo.dolcemusic

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/** 关闭电池优化:避免听歌时被系统杀后台。 */
object Battery {
    fun isIgnoring(c: Context): Boolean {
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(c.packageName)
    }

    /** 跳转到系统的应用电池限制设置,请用户选「无限制」/允许后台运行。 */
    fun openSettings(c: Context) {
        try {
            c.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:" + c.packageName))
            )
        } catch (e: Exception) {
            try {
                c.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:" + c.packageName))
                )
            } catch (e2: Exception) {
                try { c.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                catch (e3: Exception) { /* 系统不支持,忽略 */ }
            }
        }
    }
}
