package com.sjiashuo.dolcemusic

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * 所有界面的基类:红粉青蛾主题要在界面创建前套上粉色主题(配色),
 * 字体是插件下载的 Mochi Mono,界面建好后统一换上(标题粗体,其他细体)。
 * 在设置里换了主题后,退回之前打开的界面时也要跟着换,不能还停在旧主题。
 */
open class BaseActivity : AppCompatActivity() {
    private var appliedTheme: String? = null

    // 界面语言以设置里选的为准,不只靠系统/AppCompat 的 per-app language
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Prefs.wrapLocale(newBase))
    }
    private var fontListenerAdded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        appliedTheme = Prefs.effectiveTheme(this) + "|" + Prefs.isMonet(this)
        if (Prefs.isPink(this)) setTheme(R.style.Theme_Dolce_Pink)
        // 莫奈取色:安卓12+按壁纸颜色套系统动态色覆盖强调色和渐变
        if (Prefs.isMonet(this) && Prefs.monetSupported())
            theme.applyStyle(R.style.ThemeOverlayDolceMonet, true)
        super.onCreate(savedInstanceState)
    }

    override fun setContentView(view: View?) {
        super.setContentView(view)
        applyStatusBarInset()
        applyPinkFont()
    }

    /** targetSdk 35+ 系统强制沉浸式,内容会顶到状态栏下面;给根布局加上状态栏高度的顶部内边距 */
    private fun applyStatusBarInset() {
        val root = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return
        val baseTop = root.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(v.paddingLeft, baseTop + top, v.paddingRight, v.paddingBottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        applyStatusBarInset()
        applyPinkFont()
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
        super.setContentView(view, params)
        applyStatusBarInset()
        applyPinkFont()
    }

    private fun applyPinkFont() {
        if (!Prefs.isPink(this)) return
        Fonts.apply(window.decorView)
        if (!fontListenerAdded) {
            fontListenerAdded = true
            // 列表、标签等后建的控件在布局完成时再补换字体
            window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
                if (Prefs.isPink(this)) Fonts.apply(window.decorView)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != null && appliedTheme != Prefs.effectiveTheme(this) + "|" + Prefs.isMonet(this)) recreate()
        else applyPinkFont()
    }
}
