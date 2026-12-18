package app.groove.local

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import app.groove.local.databinding.ActivitySongListBinding

class SongListActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context, kind: String, key: String, title: String) =
            ctx.startActivity(Intent(ctx, SongListActivity::class.java).putExtra("kind", kind).putExtra("key", key).putExtra("title", title))
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivitySongListBinding.inflate(layoutInflater); setContentView(b.root)
        val key = intent.getStringExtra("key")
        val songs = (if (intent.getStringExtra("kind") == "album") Library.albums.firstOrNull { it.id.toString() == key }?.songs
                     else Library.artists.firstOrNull { it.name == key }?.songs) ?: emptyList()
        b.toolbar.title = intent.getStringExtra("title")
        b.toolbar.subtitle = getString(R.string.song_count, songs.size)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.toolbar.inflateMenu(R.menu.main)
        b.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_shuffle -> if (songs.isNotEmpty()) PlayerConnection.play(this, songs, songs.indices.random(), true)
                R.id.action_more -> MoreMenu.show(this, b.toolbar.findViewById<View>(R.id.action_more) ?: b.toolbar)
            }
            true
        }
        val a = SongAdapter(songs) { i -> PlayerConnection.play(this, songs, i) }
        b.list.layoutManager = LinearLayoutManager(this); b.list.adapter = a
        PlayerConnection.observeCurrent(this, this) { a.currentId = it }
    }
}
