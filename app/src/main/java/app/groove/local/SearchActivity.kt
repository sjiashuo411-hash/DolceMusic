package app.groove.local

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import app.groove.local.databinding.ActivitySearchBinding

/** 搜索:按歌名 / 艺术家 / 专辑实时过滤,点结果在全部歌曲队列中播放 */
class SearchActivity : AppCompatActivity() {
    private lateinit var b: ActivitySearchBinding
    private var results: List<Song> = emptyList()
    private var adapter: SongAdapter? = null
    private var currentId: String? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivitySearchBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.list.layoutManager = LinearLayoutManager(this)
        b.query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { update(s?.toString().orEmpty()) }
        })
        PlayerConnection.observeCurrent(this, this) { currentId = it; adapter?.currentId = it }
        if (Library.songs.isEmpty() && Prefs.isScanDone(this)) {
            Thread {
                Library.load(applicationContext)
                runOnUiThread { if (!isDestroyed) update(b.query.text.toString()) }
            }.start()
        } else {
            update("")
        }
        b.query.requestFocus()
    }

    private fun update(query: String) {
        val key = query.trim().lowercase()
        results = if (key.isEmpty()) Library.songs else Library.songs.filter {
            it.title.lowercase().contains(key) ||
                it.artist.lowercase().contains(key) ||
                it.album.lowercase().contains(key)
        }
        val a = SongAdapter(results, enableSelection = false) { idx ->
            val song = results.getOrNull(idx)
            if (song != null) {
                val fullIndex = Library.songs.indexOfFirst { it.id == song.id }
                if (fullIndex >= 0) PlayerConnection.play(this, Library.songs, fullIndex)
            }
        }
        a.currentId = currentId
        adapter = a
        b.list.adapter = a
        b.empty.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
        b.list.visibility = if (results.isEmpty()) View.GONE else View.VISIBLE
    }
}
