package app.groove.local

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
import app.groove.local.databinding.FragmentLibraryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** 模式:0 歌曲 / 1 播放列表(在歌曲旁边) / 2 专辑 / 3 艺术家 */
class LibraryFragment : Fragment() {
    companion object { fun newInstance(mode: Int) = LibraryFragment().apply { arguments = bundleOf("mode" to mode) } }

    private var playlistAdapter: PlaylistAdapter? = null
    private var pendingDelete: List<Song> = emptyList()

    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && pendingDelete.isNotEmpty()) {
            SongDeleter.afterSystemDelete(requireContext(), pendingDelete) {
                if (isAdded) requireActivity().recreate()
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
                b.list.layoutManager = LinearLayoutManager(ctx)
                b.list.adapter = a
                b.empty.visibility = if (Library.songs.isEmpty()) View.VISIBLE else View.GONE
                PlayerConnection.observeCurrent(ctx, viewLifecycleOwner) { a.currentId = it }
                SelectionBar(b.root, a) { songs ->
                    pendingDelete = songs
                    SongDeleter.confirmAndDelete(requireActivity(), songs, deleteLauncher) { deleted ->
                        SongDeleter.afterSystemDelete(ctx, deleted) {
                            if (isAdded) requireActivity().recreate()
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
                b.list.adapter = AlbumAdapter(Library.albums) { SongListActivity.open(ctx, "album", it.id.toString(), it.name) }
            }
            else -> {
                b.list.layoutManager = LinearLayoutManager(ctx)
                b.list.adapter = ArtistAdapter(Library.artists) { SongListActivity.open(ctx, "artist", it.name, it.name) }
            }
        }
        return b.root
    }

    override fun onResume() {
        super.onResume()
        // 从歌曲页添加/删除播放列表回来时刷新
        if (requireArguments().getInt("mode") == 1) {
            view?.let { root ->
                val b = FragmentLibraryBinding.bind(root)
                refreshPlaylists(b)
            }
        }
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
