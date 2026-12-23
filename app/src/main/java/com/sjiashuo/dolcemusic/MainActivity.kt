package com.sjiashuo.dolcemusic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.sjiashuo.dolcemusic.databinding.ActivityMainBinding
import com.google.android.material.tabs.TabLayoutMediator

class MainActivity : BaseActivity() {
    private lateinit var b: ActivityMainBinding
    private var loadedVersion = -1
    private var loading = false
    private var askedNotif = false
    private val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val askAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) load() else if (::b.isInitialized) b.permissionGroup.visibility = View.VISIBLE
    }
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        // 首次进入先看简单介绍,看完点进入后永不再弹
        if (!Prefs.isIntroSeen(this) && !isExternalAudio(intent)) {
            startActivity(android.content.Intent(this, IntroActivity::class.java))
            finish()
            return
        }
        b = ActivityMainBinding.inflate(layoutInflater); setContentView(b.root)
        showShortcutEasterEgg(intent)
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
        handleExternalAudio(intent)
        b.grantButton.setOnClickListener { askAudio.launch(audioPerm) }
        b.addMusicButton.setOnClickListener { startActivity(android.content.Intent(this, ScanActivity::class.java)) }
        // 标签页只建一次,并且在读歌曲之前就建好。以前是后台读完歌曲才给
        // ViewPager 设适配器:长时间后台后进程/界面被系统回收再恢复时,
        // 恢复出来的页面和迟到的适配器对不上,歌曲页就变空白,
        // 只能删后台重开。现在页面先建好,歌曲读完后刷新页面内容。
        b.pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 4
            override fun createFragment(p: Int): Fragment = LibraryFragment.newInstance(p)
        }
        val titles = intArrayOf(R.string.tab_songs, R.string.tab_playlists, R.string.tab_albums, R.string.tab_artists)
        TabLayoutMediator(b.tabs, b.pager) { t, p -> t.setText(titles[p]) }.attach()
        if (checkSelfPermission(audioPerm) == PackageManager.PERMISSION_GRANTED) load() else askAudio.launch(audioPerm)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showShortcutEasterEgg(intent)
        handleExternalAudio(intent)
    }

    private fun isExternalAudio(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_VIEW && intent.data != null

    /** 其他应用里用 Dolce Music 打开音频:直接播放该文件并进播放界面,底部播放条留下痕迹 */
    private fun handleExternalAudio(intent: Intent?) {
        if (!isExternalAudio(intent)) return
        val uri = intent!!.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) { /* 对方没给持久权限也能播这一次 */ }
        Thread {
            var title = ""
            var artist = ""
            try {
                contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) title = c.getString(0) ?: ""
                }
            } catch (e: Exception) { }
            try {
                val mmr = android.media.MediaMetadataRetriever()
                mmr.setDataSource(this, uri)
                mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }?.let { title = it }
                artist = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
                mmr.release()
            } catch (e: Exception) { }
            if (title.isBlank()) title = uri.lastPathSegment ?: "Dolce Music"
            title = title.substringBeforeLast('.').ifBlank { title }
            val song = Song(-(uri.toString().hashCode().toLong()), title, artist, "", -1L, 0, uri)
            runOnUiThread {
                PlayerConnection.play(this, listOf(song), 0)
                startActivity(Intent(this, NowPlayingActivity::class.java))
            }
        }.start()
    }

    // 长按图标快捷方式彩蛋:点进来先被吓一跳
    private fun showShortcutEasterEgg(intent: Intent?) {
        if (intent?.action == "com.sjiashuo.dolcemusic.action.SHORTCUT_EASTER_EGG") {
            Toast.makeText(this, R.string.shortcut_easter_egg, Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::b.isInitialized) return
        if (checkSelfPermission(audioPerm) != PackageManager.PERMISSION_GRANTED) {
            // 权限被收回时显示授权提示,不要留一个空白歌曲页
            b.emptyGroup.visibility = View.GONE
            b.contentFrame.visibility = View.VISIBLE
            b.permissionGroup.visibility = View.VISIBLE
            return
        }
        if (!Prefs.isScanDone(this)) {
            // 没扫描过:无论去哪回来都停在空界面,必须点扫描
            b.permissionGroup.visibility = View.GONE
            b.emptyGroup.visibility = View.VISIBLE
            b.contentFrame.visibility = View.GONE
            return
        }
        b.permissionGroup.visibility = View.GONE
        b.emptyGroup.visibility = View.GONE
        b.contentFrame.visibility = View.VISIBLE
        when {
            // 长时间后台回来发现歌曲没了(进程被回收/媒体库当时没读到):
            // 自动重新读取,不用删后台重开
            Library.songs.isEmpty() -> load()
            // 在其它页面删了歌/重新扫描回来:只刷新页面,不重建整个界面
            loadedVersion >= 0 && Library.version != loadedVersion -> refreshPages()
        }
    }

    private fun refreshPages() {
        loadedVersion = Library.version
        supportFragmentManager.fragments.forEach { (it as? LibraryFragment)?.refreshLibrary() }
    }

    private fun load() {
        b.permissionGroup.visibility = View.GONE
        // 首次启动:授权后不直接扫描,先显示空空如也,点添加音乐去扫描
        if (!Prefs.isScanDone(this)) {
            b.emptyGroup.visibility = View.VISIBLE
            b.contentFrame.visibility = View.GONE
            return
        }
        b.emptyGroup.visibility = View.GONE
        b.contentFrame.visibility = View.VISIBLE
        if (loading) return
        loading = true
        Thread {
            // 长时间后台后刚恢复时媒体库可能还没就绪:读失败或读到空的就
            // 稍等重试几次,而不是直接把空列表显示出来
            var attempt = 0
            while (true) {
                val ok = Library.load(applicationContext)
                if ((ok && Library.songs.isNotEmpty()) || attempt >= 2) break
                attempt++
                try { Thread.sleep(700) } catch (e: InterruptedException) { break }
            }
            runOnUiThread {
                loading = false
                if (isDestroyed || isFinishing) return@runOnUiThread
                refreshPages()
                // 恢复上次没播完的音乐到底部播放条(暂停状态,不自动播放)
                PlayerConnection.restoreLast(this)
                if (!askedNotif && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askedNotif = true
                    askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }.start()
    }
}
