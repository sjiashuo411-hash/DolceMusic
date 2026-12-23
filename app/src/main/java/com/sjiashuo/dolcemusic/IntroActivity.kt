package com.sjiashuo.dolcemusic

import android.content.Intent
import android.os.Bundle
import android.view.View
import com.sjiashuo.dolcemusic.databinding.ActivityIntroBinding

/**
 * 首次进入的简单介绍,共三页:
 * 第 1 页介绍:音乐播放栏左滑右滑切换歌曲;
 * 第 2 页主题:白色回忆 / 夜黑风高 / 跟随系统,点选立即生效;
 * 第 3 页进入:让我们回归纯粹的听歌吧。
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
        showPage(page)
        refreshThemeSelection()
        b.introThemeWhite.setOnClickListener { chooseTheme("white") }
        b.introThemeDark.setOnClickListener { chooseTheme("dark") }
        b.introThemeSystem.setOnClickListener { chooseTheme("system") }
        b.introNext.setOnClickListener {
            when (page) {
                0 -> { page = 1; showPage(page) }
                1 -> { page = 2; showPage(page) }
                else -> {
                    Prefs.setIntroSeen(this)
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("intro_page", page)
    }

    private fun showPage(p: Int) {
        b.introPage1.visibility = if (p == 0) View.VISIBLE else View.GONE
        b.introPage2.visibility = if (p == 1) View.VISIBLE else View.GONE
        b.introPage3.visibility = if (p == 2) View.VISIBLE else View.GONE
        b.introNext.contentDescription =
            getString(if (p == 2) R.string.intro_enter else R.string.intro_next)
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
