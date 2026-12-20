package app.groove.local

import android.content.Context
import android.widget.EditText
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject

/** 用户播放列表:id + 名称 + 歌曲 id 顺序,存在 SharedPreferences 的 JSON 里 */
data class Playlist(val id: String, val name: String, val songIds: List<Long>)

object Playlists {
    private const val KEY = "playlists_json"

    fun list(c: Context): List<Playlist> {
        val raw = Prefs.sp(c).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ids = o.optJSONArray("songs") ?: JSONArray()
                Playlist(
                    o.optString("id"),
                    o.optString("name"),
                    (0 until ids.length()).map { ids.optLong(it) }
                )
            }.filter { it.id.isNotEmpty() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(c: Context, playlists: List<Playlist>) {
        val arr = JSONArray()
        for (p in playlists) {
            val ids = JSONArray()
            p.songIds.forEach { ids.put(it) }
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", ids))
        }
        Prefs.sp(c).edit().putString(KEY, arr.toString()).apply()
    }

    fun create(c: Context, name: String, songIds: List<Long> = emptyList()): Playlist {
        val p = Playlist(System.currentTimeMillis().toString(), name, songIds.distinct())
        save(c, list(c) + p)
        return p
    }

    fun rename(c: Context, id: String, name: String) =
        save(c, list(c).map { if (it.id == id) it.copy(name = name) else it })

    fun delete(c: Context, id: String) = save(c, list(c).filter { it.id != id })

    /** 往播放列表里加歌(去重),返回实际新增的数量 */
    fun addSongs(c: Context, id: String, songIds: List<Long>): Int {
        var added = 0
        save(c, list(c).map { p ->
            if (p.id != id) p else {
                val merged = (p.songIds + songIds).distinct()
                added = merged.size - p.songIds.size
                p.copy(songIds = merged)
            }
        })
        return added
    }

    fun removeSongs(c: Context, id: String, songIds: Collection<Long>) =
        save(c, list(c).map { p ->
            if (p.id == id) p.copy(songIds = p.songIds.filter { it !in songIds }) else p
        })

    /** 歌曲被从设备删除后,从所有播放列表里清掉 */
    fun purgeSongs(c: Context, songIds: Collection<Long>) =
        save(c, list(c).map { p -> p.copy(songIds = p.songIds.filter { it !in songIds }) })

    fun byId(c: Context, id: String?): Playlist? = list(c).firstOrNull { it.id == id }

    /** 播放列表里的歌曲(按添加顺序,已删除的歌自动跳过) */
    fun songsOf(c: Context, p: Playlist): List<Song> {
        val byId = Library.songs.associateBy { it.id }
        return p.songIds.mapNotNull { byId[it] }
    }
}

/** 添加到播放列表 / 新建播放列表的弹窗 */
object PlaylistUi {

    fun showAddDialog(c: Context, songIds: List<Long>, onDone: () -> Unit = {}) {
        if (songIds.isEmpty()) return
        val playlists = Playlists.list(c)
        val names = playlists.map { "${it.name} (${Playlists.songsOf(c, it).size})" } +
            c.getString(R.string.playlist_create)
        MaterialAlertDialogBuilder(c)
            .setTitle(R.string.add_to_playlist)
            .setItems(names.toTypedArray()) { _, which ->
                if (which < playlists.size) {
                    val p = playlists[which]
                    val added = Playlists.addSongs(c, p.id, songIds)
                    Toast.makeText(
                        c,
                        if (added > 0) c.getString(R.string.added_to_playlist, p.name)
                        else c.getString(R.string.already_in_playlist, p.name),
                        Toast.LENGTH_SHORT
                    ).show().also { Fonts.applyDialog(it) }
                    onDone()
                } else {
                    showCreateDialog(c, songIds, onDone)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show().also { Fonts.applyDialog(it) }
    }

    fun showCreateDialog(c: Context, songIds: List<Long> = emptyList(), onDone: () -> Unit = {}) {
        val input = EditText(c).apply {
            hint = c.getString(R.string.playlist_name_hint)
            setText(c.getString(R.string.playlist_default_name, Playlists.list(c).size + 1))
            setSelection(text.length)
            setSingleLine()
        }
        val pad = (20 * c.resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(c).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(c)
            .setTitle(R.string.playlist_create)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim().ifEmpty {
                    c.getString(R.string.playlist_default_name, Playlists.list(c).size + 1)
                }
                val p = Playlists.create(c, name, songIds)
                if (songIds.isNotEmpty()) {
                    Toast.makeText(c, c.getString(R.string.added_to_playlist, p.name), Toast.LENGTH_SHORT).show()
                }
                onDone()
            }
            .setNegativeButton(R.string.cancel, null)
            .show().also { Fonts.applyDialog(it) }
    }

    fun showRenameDialog(c: Context, p: Playlist, onDone: () -> Unit = {}) {
        val input = EditText(c).apply {
            setText(p.name)
            setSelection(text.length)
            setSingleLine()
        }
        val pad = (20 * c.resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(c).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(c)
            .setTitle(R.string.rename)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) Playlists.rename(c, p.id, name)
                onDone()
            }
            .setNegativeButton(R.string.cancel, null)
            .show().also { Fonts.applyDialog(it) }
    }
}
