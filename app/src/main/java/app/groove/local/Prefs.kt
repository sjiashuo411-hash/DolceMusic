package app.groove.local

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

class GrooveApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.applyTheme(this)
    }
}

object Prefs {
    fun sp(c: Context) = c.applicationContext.getSharedPreferences("groove", Context.MODE_PRIVATE)

    /** 默认夜间模式 */
    fun isNight(c: Context) = sp(c).getBoolean("night", true)
    fun setNight(c: Context, v: Boolean) { sp(c).edit().putBoolean("night", v).apply(); applyTheme(c) }

    fun applyTheme(c: Context) = AppCompatDelegate.setDefaultNightMode(
        if (isNight(c)) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
    )
}
