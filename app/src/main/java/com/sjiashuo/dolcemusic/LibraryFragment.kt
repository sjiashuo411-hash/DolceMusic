package com.sjiashuo.dolcemusic

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.sjiashuo.dolcemusic.databinding.FragmentLibraryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** 模式:0 歌曲 / 1 播放列表(在歌曲旁边) / 2 专辑 / 3 艺术家 */
class LibraryFragment : Fragment() {
    companion object { fun newInstance(mode: Int) = LibraryFragment().apply { arguments = bundleOf("mode" to mode) } }

    private var playlistAdapter: PlaylistAdapter? = null
    private var songAdapter: SongAdapter? = null
    private var albumAdapter: AlbumAdapter? = null
    private var artistAdapter: ArtistAdapter? = null
    private var shownVersion = -1
    private var pendingDelete: List<Song> = emptyList()

    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && pendingDelete.isNotEmpty()) {
            SongDeleter.afterSystemDelete(requireContext(), pendingDelete) {
                if (isAdded) refreshLibrary()
            }
        }
        pendingDelete = emptyList()
    }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val b = FragmentLibraryBinding.inflate(i, c, false)
        val ctx = requireContext()
        when (requireArguments().getInt("mode")) {
            0 -> {
                lateinit var a: SongAdapter
                a = SongAdapter(
                    Library.songs,
                    onFavoriteToggled = { _, _ -> a.resortFavorites(ctx) }
                ) { idx -> PlayerConnection.play(ctx, a.items, idx) }
                songAdapter = a
                b.list.layoutManager = LinearLayoutManager(ctx)
                b.list.adapter = a
                b.empty.visibility = if (Library.songs.isEmpty()) View.VISIBLE else View.GONE
                PlayerConnection.observeCurrent(ctx, viewLifecycleOwner) { a.currentId = it }
                SelectionBar(b.root, a) { songs ->
                    pendingDelete = songs
                    SongDeleter.confirmAndDelete(requireActivity(), songs, deleteLauncher) { deleted ->
                        SongDeleter.afterSystemDelete(ctx, deleted) {
                            if (isAdded) refreshLibrary()
                        }
                    }
                }
                val back = object : OnBackPressedCallback(false) {
                    override fun handleOnBackPressed() { a.exitSelection() }
                }
                requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)
                val prev = a.onSelectionChanged
                a.onSelectionChanged = { n -> prev?.invoke(n); back.isEnabled = a.selectionMode }
            }
            1 -> {
                val a = PlaylistAdapter(
                    Playlists.list(ctx),
                    onClick = { p -> SongListActivity.open(ctx, "playlist", p.id, p.name) },
                    onLongClick = { p -> showPlaylistMenu(p) { refreshPlaylists(b) } }
                )
                playlistAdapter = a
                b.list.layoutManager = LinearLayoutManager(ctx)
                b.list.adapter = a
                b.createPlaylist.visibility = View.VISIBLE
                b.createPlaylist.setOnClickListener {
                    PlaylistUi.showCreateDialog(ctx) { refreshPlaylists(b) }
                }
                refreshPlaylists(b)
            }
            2 -> {
                val dp = resources.displayMetrics.run { widthPixels / density }
                b.list.layoutManager = GridLayoutManager(ctx, maxOf(2, (dp / 180).toInt()))
                val a = AlbumAdapter(Library.albums) { SongListActivity.open(ctx, "album", it.id.toString(), it.name) }
                albumAdapter = a
                b.list.adapter = a
                b.empty.visibility = if (Library.albums.isEmpty()) View.VISIBLE else View.GONE
            }
            else -> {
                b.list.layoutManager = LinearLayoutManager(ctx)
                val a = ArtistAdapter(Library.artists) { SongListActivity.open(ctx, "artist", it.name, it.name) }
                artistAdapter = a
                b.list.adapter = a
                b.empty.visibility = if (Library.artists.isEmpty()) View.VISIBLE else View.GONE
            }
        }
        shownVersion = Library.version
        return b.root
    }

    override fun onResume() {
        super.onResume()
        refreshLibrary()
    }

    /**
     * 音乐库重新加载后刷新本页。长时间后台后进程/界面被系统回收再恢复时,
     * 本页可能是在歌曲加载完之前建好的(拿到空列表),靠这里补上,
     * 不用删后台重开。数据没变时不刷新,避免打断滚动和多选。
     */
    fun refreshLibrary() {
        val root = view ?: return
        val b = FragmentLibraryBinding.bind(root)
        when (requireArguments().getInt("mode")) {
            0 -> if (shownVersion != Library.version) {
                songAdapter?.updateItems(Library.songs)
                b.empty.visibility = if (Library.songs.isEmpty()) View.VISIBLE else View.GONE
            }
            1 -> refreshPlaylists(b)
            2 -> if (shownVersion != Library.version) {
                albumAdapter?.updateItems(Library.albums)
                b.empty.visibility = if (Library.albums.isEmpty()) View.VISIBLE else View.GONE
            }
            else -> if (shownVersion != Library.version) {
                artistAdapter?.updateItems(Library.artists)
                b.empty.visibility = if (Library.artists.isEmpty()) View.VISIBLE else View.GONE
            }
        }
        shownVersion = Library.version
    }

    private fun refreshPlaylists(b: FragmentLibraryBinding) {
        val playlists = Playlists.list(requireContext())
        playlistAdapter?.updateItems(playlists)
        b.empty.text = getString(R.string.playlist_empty)
        b.empty.visibility = if (playlists.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showPlaylistMenu(p: Playlist, onChanged: () -> Unit) {
        val ctx = requireContext()
        MaterialAlertDialogBuilder(ctx)
            .setTitle(p.name)
            .setItems(arrayOf(getString(R.string.rename), getString(R.string.delete))) { _, which ->
                if (which == 0) {
                    PlaylistUi.showRenameDialog(ctx, p, onChanged)
                } else {
                    MaterialAlertDialogBuilder(ctx)
                        .setTitle(R.string.delete_playlist_title)
                        .setMessage(getString(R.string.delete_playlist_desc, p.name))
                        .setPositiveButton(R.string.delete) { _, _ ->
                            Playlists.delete(ctx, p.id)
                            Toast.makeText(ctx, R.string.playlist_deleted, Toast.LENGTH_SHORT).show()
                            onChanged()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show().also { Fonts.applyDialog(it) }
                }
            }
            .show().also { Fonts.applyDialog(it) }
    }
}
