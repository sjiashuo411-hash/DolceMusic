package app.groove.local

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * 所有界面的基类:红粉青蛾主题要在界面创建前套上粉色主题(配色+字体),
 * 其他主题用默认的 Theme.Groove,白/黑由夜间模式决定。
 * 在设置里换了主题后,退回之前打开的界面时也要跟着换,不能还停在旧主题。
 */
open class BaseActivity : AppCompatActivity() {
    private var appliedTheme: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        appliedTheme = Prefs.theme(this)
        if (Prefs.isPink(this)) setTheme(R.style.Theme_Groove_Pink)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != null && appliedTheme != Prefs.theme(this)) recreate()
    }
}
