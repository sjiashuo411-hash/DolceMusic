package com.sjiashuo.dolcemusic

import android.content.Context
import android.media.audiofx.Equalizer

/** 均衡器引擎:挂在 ExoPlayer 的 audio session 上,设置保存在 SharedPreferences。播放服务与界面在同一进程,直接共享。 */
object EqEngine {
    private var eq: Equalizer? = null
    private var appCtx: Context? = null
    val equalizer: Equalizer? get() = eq

    private fun sp() = Prefs.sp(appCtx!!)

    fun attach(ctx: Context, sessionId: Int) {
        appCtx = ctx.applicationContext
        release()
        if (sessionId == 0) return
        try {
            eq = Equalizer(0, sessionId)
            applySaved()
        } catch (t: Throwable) { eq = null }
    }

    fun release() {
        try { eq?.release() } catch (_: Throwable) { }
        eq = null
    }

    var enabled: Boolean
        get() = sp().getBoolean("eq_on", false)
        set(v) { sp().edit().putBoolean("eq_on", v).apply(); try { eq?.enabled = v } catch (_: Throwable) { } }

    /** 空字符串表示"自定义" */
    var presetName: String
        get() = sp().getString("eq_preset", "") ?: ""
        set(v) { sp().edit().putString("eq_preset", v).apply() }

    fun levels(): IntArray {
        val e = eq ?: return IntArray(0)
        return IntArray(e.numberOfBands.toInt()) { e.getBandLevel(it.toShort()).toInt() }
    }

    fun setBand(i: Int, level: Int) {
        val e = eq ?: return
        try { e.setBandLevel(i.toShort(), level.toShort()) } catch (_: Throwable) { }
        sp().edit().putInt("eq_b$i", level).putString("eq_preset", "").apply()
    }

    fun usePreset(p: Int) {
        val e = eq ?: return
        try { e.usePreset(p.toShort()) } catch (_: Throwable) { return }
        saveLevels(); presetName = e.getPresetName(p.toShort())
    }

    fun reset() {
        val e = eq ?: return
        for (i in 0 until e.numberOfBands.toInt()) try { e.setBandLevel(i.toShort(), 0) } catch (_: Throwable) { }
        saveLevels(); presetName = ""
    }

    private fun saveLevels() {
        val ed = sp().edit()
        levels().forEachIndexed { i, l -> ed.putInt("eq_b$i", l) }
        ed.apply()
    }

    private fun applySaved() {
        val e = eq ?: return
        val min = e.bandLevelRange[0].toInt(); val max = e.bandLevelRange[1].toInt()
        for (i in 0 until e.numberOfBands.toInt()) {
            if (sp().contains("eq_b$i")) try { e.setBandLevel(i.toShort(), sp().getInt("eq_b$i", 0).coerceIn(min, max).toShort()) } catch (_: Throwable) { }
        }
        try { e.enabled = enabled } catch (_: Throwable) { }
    }
}
