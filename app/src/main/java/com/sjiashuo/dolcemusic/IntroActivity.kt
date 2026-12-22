package com.sjiashuo.dolcemusic

import android.content.Intent
import android.os.Bundle
import android.view.View
import com.sjiashuo.dolcemusic.databinding.ActivityIntroBinding

/**
 * 首次进入的简单介绍,共两页:
 * 第 1 页:音乐播放栏左滑右滑切换歌曲;第 2 页:让我们回归纯粹的听歌吧。
 * 点「进入 APP」后标记已看过,之后永不再弹。按返回键直接退出应用,不标记。
 */
class IntroActivity : BaseActivity() {
    private lateinit var b: ActivityIntroBinding
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityIntroBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.introNext.setOnClickListener {
            if (page == 0) {
                page = 1
                b.introPage1.visibility = View.GONE
                b.introPage2.visibility = View.VISIBLE
                b.introNext.setText(R.string.intro_enter)
            } else {
                Prefs.setIntroSeen(this)
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }
    }
}
