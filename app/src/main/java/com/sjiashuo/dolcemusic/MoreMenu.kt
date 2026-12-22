package com.sjiashuo.dolcemusic

import android.app.Activity
import android.content.Intent
import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.PopupMenu

/** 标题栏右上角"更多"菜单:搜索 / 均衡器 / 定时关闭 / 设置 */
object MoreMenu {
    fun show(a: Activity, anchor: View) {
        PopupMenu(a, anchor, Gravity.END).apply {
            inflate(R.menu.menu_more)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    R.id.action_search -> a.startActivity(Intent(a, SearchActivity::class.java))
                    R.id.action_equalizer -> a.startActivity(Intent(a, EqualizerActivity::class.java))
                    R.id.action_sleep -> SleepTimer.showDialog(a)
                    R.id.action_settings -> a.startActivity(Intent(a, SettingsActivity::class.java))
                }
                true
            }
            show()
        }
    }
}
