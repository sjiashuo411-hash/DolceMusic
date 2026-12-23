package com.sjiashuo.dolcemusic

import android.content.Intent
import android.os.Bundle
import android.view.View
import com.sjiashuo.dolcemusic.databinding.ActivityIntroBinding

/**
 * 首次进入的简单介绍,共四页:
 * 第 1 页介绍:音乐播放栏左滑右滑切换歌曲;
 * 第 2 页主题:白色回忆 / 夜黑风高 / 跟随系统,点选立即生效;
 * 第 3 页电池:关闭电池优化,跳转系统应用限制设置;
 * 第 4 页进入:让我们回归纯粹的听歌吧。
 * 每页底部都是圆形箭头按钮,最后一页点它进入 APP 并标记已看过,之后永不再弹。
 * 按返回键直接退出应用,不标记。
 */
class IntroActivity : BaseActivity() {
    private lateinit var b: ActivityIntroBinding
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityIntroBinding.inflate(layoutInflater)
        setContentView(b.root)
        page = savedInstanceState?.getInt("intro_page", 0) ?: 0
        showPage(page, animate = true)
        startArrowBounce()
        refreshThemeSelection()
        b.introThemeWhite.setOnClickListener { chooseTheme("white") }
        b.introThemeDark.setOnClickListener { chooseTheme("dark") }
        b.introThemeSystem.setOnClickListener { chooseTheme("system") }
        b.introBatteryOpen.setOnClickListener { Battery.openSettings(this) }
        refreshBatteryStatus()
        b.introNext.setOnClickListener {
            when (page) {
                0 -> { page = 1; showPage(page, animate = true) }
                1 -> { page = 2; showPage(page, animate = true) }
                2 -> { page = 3; showPage(page, animate = true) }
                else -> {
                    Prefs.setIntroSeen(this)
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshBatteryStatus()
    }

    private fun refreshBatteryStatus() {
        b.introBatteryStatus.text = getString(
            if (Battery.isIgnoring(this)) R.string.battery_done else R.string.battery_not_done
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("intro_page", page)
    }

    private fun showPage(p: Int, animate: Boolean = false) {
        val pages = listOf(b.introPage1, b.introPage2, b.introPageBattery, b.introPage3)
        pages.forEachIndexed { i, v -> v.visibility = if (i == p) View.VISIBLE else View.GONE }
        b.introNext.contentDescription =
            getString(if (p == 3) R.string.intro_enter else R.string.intro_next)
        if (animate) animatePageIn(pages[p])
    }

    /** 页面入场:整体淡入上滑,子控件依次错开出现 */
    private fun animatePageIn(pageView: View) {
        val group = pageView as? android.view.ViewGroup ?: return
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            child.alpha = 0f
            child.translationY = 48f
            child.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * 90L).setDuration(420)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
    }

    /** 圆形箭头按钮轻轻上下浮动,提示可以点 */
    private fun startArrowBounce() {
        b.introNext.animate().translationY(-10f).setDuration(650)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                b.introNext.animate().translationY(0f).setDuration(650)
                    .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                    .withEndAction { if (!isFinishing) startArrowBounce() }
                    .start()
            }.start()
    }

    private fun chooseTheme(v: String) {
        if (Prefs.theme(this) == v) { refreshThemeSelection(); return }
        // setTheme 会切换夜间模式并重建界面,onSaveInstanceState 保住当前页
        Prefs.setTheme(this, v)
        refreshThemeSelection()
    }

    private fun refreshThemeSelection() {
        val t = Prefs.theme(this)
        b.introThemeWhite.isSelected = t == "white"
        b.introThemeDark.isSelected = t == "dark"
        b.introThemeSystem.isSelected = t == "system"
    }
}
