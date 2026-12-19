package app.groove.local

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import app.groove.local.databinding.ActivitySongListBinding

/** 专辑 / 艺术家 / 播放列表的歌曲列表,支持长按多选 */
class SongListActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context, kind: String, key: String, title: String) =
            ctx.startActivity(Intent(ctx, SongListActivity::class.java).putExtra("kind", kind).putExtra("key", key).putExtra("title", title))
    }

    private lateinit var b: ActivitySongListBinding
    private lateinit var adapter: SongAdapter
    private var pendingDelete: List<Song> = emptyList()

    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && pendingDelete.isNotEmpty()) {
            SongDeleter.afterSystemDelete(this, pendingDelete) { finish() }
        }
        pendingDelete = emptyList()
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivitySongListBinding.inflate(layoutInflater); setContentView(b.root)
        val kind = intent.getStringExtra("kind")
        val key = intent.getStringExtra("key")
        fun currentSongs(): List<Song> = when (kind) {
            "album" -> Library.albums.firstOrNull { it.id.toString() == key }?.songs
            "playlist" -> Playlists.byId(this, key)?.let { Playlists.songsOf(this, it) }
            else -> Library.artists.firstOrNull { it.name == key }?.songs
        } ?: emptyList()

        b.toolbar.title = if (kind == "playlist") Playlists.byId(this, key)?.name ?: intent.getStringExtra("title")
                          else intent.getStringExtra("title")
        b.toolbar.setNavigationOnClickListener { finish() }
        b.toolbar.inflateMenu(R.menu.main)
        b.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_shuffle -> {
                    val songs = adapter.items
                    if (songs.isNotEmpty()) PlayerConnection.play(this, songs, songs.indices.random(), true)
                }
                R.id.action_more -> MoreMenu.show(this, b.toolbar.findViewById<View>(R.id.action_more) ?: b.toolbar)
            }
            true
        }

        fun refresh() {
            val songs = currentSongs()
            adapter.updateItems(songs)
            b.toolbar.subtitle = getString(R.string.song_count, songs.size)
            b.empty.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
        }

        adapter = SongAdapter(currentSongs()) { i -> PlayerConnection.play(this, adapter.items, i) }
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        PlayerConnection.observeCurrent(this, this) { adapter.currentId = it }
        refresh()

        SelectionBar(b.root, adapter) { songs ->
            if (kind == "playlist" && key != null) {
                // 播放列表里删除 = 移出列表,不删歌曲文件
                Playlists.removeSongs(this, key, songs.map { it.id })
                Toast.makeText(this, R.string.removed_from_playlist, Toast.LENGTH_SHORT).show()
                adapter.exitSelection()
                refresh()
            } else {
                pendingDelete = songs
                SongDeleter.confirmAndDelete(this, songs, deleteLauncher) { deleted ->
                    SongDeleter.afterSystemDelete(this, deleted) { finish() }
                }
            }
        }
        val back = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { adapter.exitSelection() }
        }
        onBackPressedDispatcher.addCallback(this, back)
        val prev = adapter.onSelectionChanged
        adapter.onSelectionChanged = { n -> prev?.invoke(n); back.isEnabled = adapter.selectionMode }
    }
}
