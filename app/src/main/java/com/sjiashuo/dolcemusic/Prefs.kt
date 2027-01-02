package com.sjiashuo.dolcemusic

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat


object Prefs {
    fun sp(c: Context) = c.applicationContext.getSharedPreferences("dolce", Context.MODE_PRIVATE)

    /**
     * 界面主题:white 白色回忆 / dark 夜黑风高 / system 跟随系统(默认) / pink 红粉青蛾。
     * 没选过主题的默认跟随系统:系统夜间时夜黑风高,否则白色回忆。
     */
    fun theme(c: Context): String {
        val s = sp(c)
        s.getString("theme", null)?.let { return it }
        return "system"
    }
    /** 首次进入的简单介绍:看完点进入后置 true,之后永不再弹 */
    fun isIntroSeen(c: Context) = sp(c).getBoolean("intro_seen", false)
    fun setIntroSeen(c: Context) { sp(c).edit().putBoolean("intro_seen", true).apply() }

    fun setTheme(c: Context, v: String) { sp(c).edit().putString("theme", v).apply(); applyTheme(c) }

    /** 实际生效的主题:红粉青蛾是插件,没下载解压就没有该选项,选过也先按夜黑风高显示 */
    fun effectiveTheme(c: Context): String =
        if (theme(c) == "pink" && !Plugins.isPinkInstalled(c)) "dark" else theme(c)
    fun isPink(c: Context) = effectiveTheme(c) == "pink"

    /** 外观:莫奈取色(按手机壁纸颜色调整强调色/渐变,安卓12+才有系统取色) */
    fun isMonet(c: Context) = sp(c).getBoolean("monet", false)
    fun setMonet(c: Context, v: Boolean) { sp(c).edit().putBoolean("monet", v).apply() }
    fun monetSupported() = android.os.Build.VERSION.SDK_INT >= 31

    /** 外观:播放器界面 simple 简洁(原版) / common 常见 */
    fun playerUi(c: Context) = sp(c).getString("player_ui", "simple") ?: "simple"
    fun setPlayerUi(c: Context, v: String) { sp(c).edit().putString("player_ui", v).apply() }

    /** 当前实际是不是深色(小组件配色用):跟随系统时看系统夜间状态 */
    fun isNight(c: Context): Boolean = when (effectiveTheme(c)) {
        "dark" -> true
        "system" -> (c.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        else -> false
    }

    /** 按当前主题解析 ?attr 颜色(代码里动态上色用,跟布局里的 ?attr/dolceXxx 一致) */
    fun themeColor(c: Context, attr: Int): Int {
        val tv = android.util.TypedValue()
        c.theme.resolveAttribute(attr, tv, true)
        return tv.data
    }

    /** 插件:下雪效果(默认关闭) */
    fun isSnow(c: Context) = sp(c).getBoolean("plugin_snow", false)
    fun setSnow(c: Context, v: Boolean) { sp(c).edit().putBoolean("plugin_snow", v).apply() }

    /** 高级:始终显示背景图(打开后无论歌曲有没有封面,播放界面都显示所选背景图) */
    fun isBgAlways(c: Context) = sp(c).getBoolean("bg_always", false)
    fun setBgAlways(c: Context, v: Boolean) { sp(c).edit().putBoolean("bg_always", v).apply() }

    /** 高级:背景图模糊(打开后播放背景按封面/背景图颜色模糊压暗,歌词用封面主色突出) */
    fun isBgBlur(c: Context) = sp(c).getBoolean("bg_blur", false)
    fun setBgBlur(c: Context, v: Boolean) { sp(c).edit().putBoolean("bg_blur", v).apply() }

    /** 高级:保持屏幕常亮(听歌时不熄屏,可能烧屏/耗电快) */
    fun isKeepScreenOn(c: Context) = sp(c).getBoolean("keep_screen_on", false)
    fun setKeepScreenOn(c: Context, v: Boolean) { sp(c).edit().putBoolean("keep_screen_on", v).apply() }
    /** 扫描:首次启动授权后不直接扫描,点「添加音乐」一键扫描后才录入 */
    fun isScanDone(c: Context) = sp(c).getBoolean("scan_done", false)
    fun setScanDone(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_done", v).apply() }
    fun filterShort(c: Context) = sp(c).getBoolean("scan_filter_short", true)
    fun setFilterShort(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_filter_short", v).apply() }
    fun filterSmall(c: Context) = sp(c).getBoolean("scan_filter_small", true)
    fun setFilterSmall(c: Context, v: Boolean) { sp(c).edit().putBoolean("scan_filter_small", v).apply() }
    fun excludedFolders(c: Context): Set<String> = sp(c).getStringSet("scan_excluded_folders", emptySet()) ?: emptySet()
    fun setExcludedFolders(c: Context, v: Set<String>) { sp(c).edit().putStringSet("scan_excluded_folders", v).apply() }
    fun customFolders(c: Context): Set<String> = sp(c).getStringSet("scan_custom_folders", emptySet()) ?: emptySet()
    fun setCustomFolders(c: Context, v: Set<String>) { sp(c).edit().putStringSet("scan_custom_folders", v).apply() }

    /** 高级:音频可视化(默认关闭;打开后播放界面右滑切换到可视化加歌词,左滑返回) */
    fun isVisualizer(c: Context) = sp(c).getBoolean("plugin_visualizer", false)
    fun setVisualizer(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("plugin_visualizer", v).apply()
        VisualizerTap.enabled = v
    }
    /** 可视化样式(参考 gauravk95/audio-visualizer-android):0 Blob / 1 Blast / 2 Wave / 3 Bar / 4 CircleLine / 5 Hifi */
    fun visualizerStyle(c: Context) = sp(c).getInt("visualizer_style", 0).coerceIn(0, 5)
    fun setVisualizerStyle(c: Context, v: Int) { sp(c).edit().putInt("visualizer_style", v.coerceIn(0, 5)).apply() }
    /** 播放界面上次停在哪一页:true 可视化页 / false 歌词页,退出再进恢复到这一页 */
    fun isVisualizerPage(c: Context, default: Boolean): Boolean =
        if (sp(c).contains("visualizer_page")) sp(c).getBoolean("visualizer_page", default) else default
    fun setVisualizerPage(c: Context, v: Boolean) { sp(c).edit().putBoolean("visualizer_page", v).apply() }

    /** 高级:歌词(默认关闭;打开后自动读取与歌曲同名的 .lrc 文件) */
    fun isLyrics(c: Context) = sp(c).getBoolean("plugin_lyrics", false)
    fun setLyrics(c: Context, v: Boolean) { sp(c).edit().putBoolean("plugin_lyrics", v).apply() }

    /**
     * 应用语言:system(跟随手机)/ zh-CN / en / ko / ja / hi。
     * 自己存一份在 SharedPreferences 里作为准绳:有些模拟器/系统上 AppCompat 的
     * per-app language 只记住了选择、界面却没跟着换(切了中文还是英文),
     * 所以每个界面创建时都按这里存的语言套一层 Context(BaseActivity.attachBaseContext),
     * 同时也同步给 AppCompat/系统设置。旧版本只存过 AppCompat 的,第一次读时迁移过来。
     */
    fun language(c: Context): String {
        sp(c).getString("language", null)?.let { return it }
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

    fun setLanguage(c: Context, tag: String) {
        sp(c).edit().putString("language", tag).apply()
        val locales = if (tag == "system") LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** 按所选语言套一层 Context;跟随系统时原样返回 */
    fun wrapLocale(c: Context): Context {
        val tag = language(c)
        if (tag == "system") return c
        val locale = java.util.Locale.forLanguageTag(tag)
        val config = android.content.res.Configuration(c.resources.configuration)
        config.setLocales(android.os.LocaleList(locale))
        return c.createConfigurationContext(config)
    }

    /** 给非 Activity 的地方(小组件、音乐库、提示)用的所选语言 Context */
    fun localizedContext(c: Context): Context = wrapLocale(c)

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
        when (effectiveTheme(c)) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "system" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_NO   // 白色回忆 / 红粉青蛾
        }
    )
}
