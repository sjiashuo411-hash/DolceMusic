package app.groove.local

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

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

    /** 插件:下雪效果(默认关闭) */
    fun isSnow(c: Context) = sp(c).getBoolean("plugin_snow", false)
    fun setSnow(c: Context, v: Boolean) { sp(c).edit().putBoolean("plugin_snow", v).apply() }

    /** 高级:始终显示背景图(打开后无论歌曲有没有封面,播放界面都显示所选背景图) */
    fun isBgAlways(c: Context) = sp(c).getBoolean("bg_always", false)
    fun setBgAlways(c: Context, v: Boolean) { sp(c).edit().putBoolean("bg_always", v).apply() }

    /** 高级:背景图模糊(打开后播放背景按封面/背景图颜色模糊压暗,歌词用封面主色突出) */
    fun isBgBlur(c: Context) = sp(c).getBoolean("bg_blur", false)
    fun setBgBlur(c: Context, v: Boolean) { sp(c).edit().putBoolean("bg_blur", v).apply() }
    /** 扫描:首次启动授权后不直接扫描,点「添加音乐」一键扫描后才录入 */
    fun isScanDone(c: Context) = sp(c).getBoolean("scan_done", false)
    fun setScanDone(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_done", v).apply() }
    /** 老用户升级:已有使用痕迹就视为已扫描,不打扰 */
    fun markScanDoneIfExistingUser(c: Context) {
        val s = sp(c)
        if (!s.getBoolean("scan_done", false) &&
            (s.contains("night") || s.contains("favorites") || s.contains("playlists_json") || s.contains("plugin_lyrics")))
            s.edit().putBoolean("scan_done", true).apply()
    }
    fun filterShort(c: Context) = sp(c).getBoolean("scan_filter_short", true)
    fun setFilterShort(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_filter_short", v).apply() }
    fun filterSmall(c: Context) = sp(c).getBoolean("scan_filter_small", true)
    fun setFilterSmall(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_filter_small", v).apply() }
    fun excludedFolders(c: Context): Set<String> = sp(c).getStringSet("scan_excluded_folders", emptySet()) ?: emptySet()
    fun setExcludedFolders(c: Context, v: Set<String>) { sp(c).edit().putStringSet("scan_excluded_folders", v).apply() }
    fun customFolders(c: Context): Set<String> = sp(c).getStringSet("scan_custom_folders", emptySet()) ?: emptySet()
    fun setCustomFolders(c: Context, v: Set<String>) { sp(c).edit().putStringSet("scan_custom_folders", v).apply() }

    /** 高级:歌词(默认关闭;打开后自动读取与歌曲同名的 .lrc 文件) */
    fun isLyrics(c: Context) = sp(c).getBoolean("plugin_lyrics", false)
    fun setLyrics(c: Context, v: Boolean) { sp(c).edit().putBoolean("plugin_lyrics", v).apply() }

    /**
     * 应用语言:system(跟随手机)/ zh-CN / en / ko / ja / hi。
     * 用 AppCompat 的 per-app language,切换后界面(含均衡器)自动重建为所选语言,
     * 并由系统/AppCompat 保存,下次启动仍然生效。
     */
    fun language(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return "system"
        return when (locales[0]?.language) {
            "zh" -> "zh-CN"
            "en" -> "en"
            "ko" -> "ko"
            "ja" -> "ja"
            "hi" -> "hi"
            else -> "system"
        }
    }

    fun setLanguage(tag: String) {
        val locales = if (tag == "system") LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** 给非 Activity 的地方(小组件、音乐库、提示)用的所选语言 Context */
    fun localizedContext(c: Context): Context {
        val tag = language()
        if (tag == "system") return c
        val config = android.content.res.Configuration(c.resources.configuration)
        config.setLocale(java.util.Locale.forLanguageTag(tag))
        return c.createConfigurationContext(config)
    }

    /** 收藏(星星)的歌曲 id 集合 */
    fun favorites(c: Context): Set<Long> =
        (sp(c).getStringSet("favorites", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()

    fun removeFavorites(c: Context, songIds: Collection<Long>) {
        val set = HashSet(sp(c).getStringSet("favorites", emptySet()) ?: emptySet())
        set.removeAll(songIds.map { it.toString() }.toSet())
        sp(c).edit().putStringSet("favorites", set).apply()
    }

    fun isFavorite(c: Context, songId: Long): Boolean =
        sp(c).getStringSet("favorites", emptySet())?.contains(songId.toString()) == true

    fun toggleFavorite(c: Context, songId: Long): Boolean {
        val set = HashSet(sp(c).getStringSet("favorites", emptySet()) ?: emptySet())
        val nowFavorite = if (set.contains(songId.toString())) {
            set.remove(songId.toString()); false
        } else {
            set.add(songId.toString()); true
        }
        sp(c).edit().putStringSet("favorites", set).apply()
        return nowFavorite
    }

    fun applyTheme(c: Context) = AppCompatDelegate.setDefaultNightMode(
        if (isNight(c)) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
    )
}
