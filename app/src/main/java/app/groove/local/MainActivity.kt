package app.groove.local

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import app.groove.local.databinding.ActivityMainBinding
import com.google.android.material.tabs.TabLayoutMediator

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private var loadedVersion = -1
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
        b.addMusicButton.setOnClickListener { startActivity(android.content.Intent(this, ScanActivity::class.java)) }
        Prefs.markScanDoneIfExistingUser(this)
        if (checkSelfPermission(audioPerm) == PackageManager.PERMISSION_GRANTED) load() else askAudio.launch(audioPerm)
    }

    override fun onResume() {
        super.onResume()
        // 在其它页面删了歌回来后刷新列表
        if (::b.isInitialized && b.emptyGroup.visibility == View.VISIBLE && Prefs.isScanDone(this) &&
            checkSelfPermission(audioPerm) == PackageManager.PERMISSION_GRANTED) load()
        else if (::b.isInitialized && loadedVersion >= 0 && Library.version != loadedVersion) recreate()
    }

    private fun load() {
        b.permissionGroup.visibility = View.GONE
        // 首次启动:授权后不直接扫描,先显示空空如也,点添加音乐去扫描
        if (!Prefs.isScanDone(this)) {
            b.emptyGroup.visibility = View.VISIBLE
            b.toolbar.visibility = View.GONE
            b.tabs.visibility = View.GONE
            runCatching { b.emptyBg.setImageDrawable(Backgrounds.drawable(this)) }
            return
        }
        b.emptyGroup.visibility = View.GONE
        b.toolbar.visibility = View.VISIBLE
        b.tabs.visibility = View.VISIBLE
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
