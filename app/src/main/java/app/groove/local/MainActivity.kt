package app.groove.local

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.TextView
import androidx.viewpager2.widget.ViewPager2
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import app.groove.local.databinding.ActivityMainBinding
import com.google.android.material.tabs.TabLayoutMediator

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private var loadedVersion = -1
    private var appliedGlass: Boolean? = null
    private val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val askAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) load() else b.permissionGroup.visibility = View.VISIBLE
    }
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityMainBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.inflateMenu(R.menu.main)
        b.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_shuffle -> {
                    val l = Library.songs
                    if (l.isNotEmpty()) PlayerConnection.play(this, l, l.indices.random(), true)
                }
                R.id.action_more -> MoreMenu.show(this, b.toolbar.findViewById<View>(R.id.action_more) ?: b.toolbar)
            }
            true
        }
        b.grantButton.setOnClickListener { askAudio.launch(audioPerm) }
        applyLiquidGlass()
        if (checkSelfPermission(audioPerm) == PackageManager.PERMISSION_GRANTED) load() else askAudio.launch(audioPerm)
    }

    override fun onResume() {
        super.onResume()
        // 从设置回来时液态玻璃开关变了就重建页面,重新布局
        if (::b.isInitialized && appliedGlass != null && appliedGlass != Prefs.isLiquidGlass(this)) recreate()
        // 在其它页面删了歌回来后刷新列表
        if (::b.isInitialized && loadedVersion >= 0 && Library.version != loadedVersion) recreate()
    }

    /**
     * 液态玻璃布局:顶部标签隐藏,播放框上移并变圆润悬浮,
     * 下面是胶囊标签(音乐/播放列表/专辑/艺术家)+ 独立搜索水滴,
     * 右上角更多按钮变玻璃水滴。关闭时恢复经典布局。
     */
    private fun applyLiquidGlass() {
        val glass = Prefs.isLiquidGlass(this)
        appliedGlass = glass
        if (!glass) return
        // 取消顶栏:标题和按钮直接浮在背景上
        b.toolbar.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        b.tabs.visibility = View.GONE
        b.glassBar.visibility = View.VISIBLE
        // 播放框上移、圆润悬浮
        val dp = resources.displayMetrics.density
        (b.miniPlayer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.leftMargin = (12 * dp).toInt(); lp.rightMargin = (12 * dp).toInt()
            lp.topMargin = (6 * dp).toInt()
            b.miniPlayer.layoutParams = lp
        }
        b.miniPlayer.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 24 * dp)
            }
        }
        b.miniPlayer.clipToOutline = true
        b.miniPlayer.setBackgroundResource(R.drawable.glass_mini)
        LiquidGlass.dropletPress(b.miniPlayer, 1.03f)
        // 胶囊标签与页面双向同步
        val tabViews = listOf(b.glassTab0, b.glassTab1, b.glassTab2, b.glassTab3)
        fun selectTab(index: Int) {
            tabViews.forEachIndexed { i, v ->
                v.setBackgroundResource(if (i == index) R.drawable.glass_pill_selected else 0)
                v.typeface = if (i == index) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
                v.setTextColor(getColor(if (i == index) R.color.glass_tab_selected_text else R.color.text_primary))
            }
        }
        selectTab(0)
        tabViews.forEachIndexed { i, v ->
            LiquidGlass.dropletPress(v, 1.08f)
            v.setOnClickListener { b.pager.setCurrentItem(i, true) }
        }
        b.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = selectTab(position)
        })
        // 独立搜索水滴
        LiquidGlass.dropletPress(b.glassSearch, 1.15f)
        b.glassSearch.setOnClickListener { startActivity(Intent(this, SearchActivity::class.java)) }
        // 右上角随机和更多:都是玻璃水滴
        b.toolbar.post {
            listOf(R.id.action_shuffle, R.id.action_more).forEach { id ->
                b.toolbar.findViewById<View>(id)?.let { btn ->
                    btn.setBackgroundResource(R.drawable.glass_circle)
                    val size = (48 * dp).toInt()
                    btn.layoutParams = btn.layoutParams.apply { width = size; height = size }
                    LiquidGlass.dropletPress(btn, 1.15f)
                }
            }
        }
    }

    private fun load() {
        b.permissionGroup.visibility = View.GONE
        Thread {
            Library.load(applicationContext)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                b.pager.adapter = object : FragmentStateAdapter(this) {
                    override fun getItemCount() = 4
                    override fun createFragment(p: Int): Fragment = LibraryFragment.newInstance(p)
                }
                val titles = intArrayOf(R.string.tab_songs, R.string.tab_playlists, R.string.tab_albums, R.string.tab_artists)
                TabLayoutMediator(b.tabs, b.pager) { t, p -> t.setText(titles[p]) }.attach()
                loadedVersion = Library.version
                // 恢复上次没播完的音乐到底部播放条(暂停状态,不自动播放)
                PlayerConnection.restoreLast(this)
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.start()
    }
}
