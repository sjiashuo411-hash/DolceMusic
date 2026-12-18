package app.groove.local

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import app.groove.local.databinding.FragmentLibraryBinding

class LibraryFragment : Fragment() {
    companion object { fun newInstance(mode: Int) = LibraryFragment().apply { arguments = bundleOf("mode" to mode) } }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?) = FragmentLibraryBinding.inflate(i, c, false).apply {
        val ctx = requireContext()
        when (requireArguments().getInt("mode")) {
            0 -> {
                val a = SongAdapter(Library.songs) { idx -> PlayerConnection.play(ctx, Library.songs, idx) }
                list.layoutManager = LinearLayoutManager(ctx); list.adapter = a
                empty.visibility = if (Library.songs.isEmpty()) View.VISIBLE else View.GONE
                PlayerConnection.observeCurrent(ctx, viewLifecycleOwner) { a.currentId = it }
            }
            1 -> {
                val dp = resources.displayMetrics.run { widthPixels / density }
                list.layoutManager = GridLayoutManager(ctx, maxOf(2, (dp / 180).toInt()))
                list.adapter = AlbumAdapter(Library.albums) { SongListActivity.open(ctx, "album", it.id.toString(), it.name) }
            }
            else -> {
                list.layoutManager = LinearLayoutManager(ctx)
                list.adapter = ArtistAdapter(Library.artists) { SongListActivity.open(ctx, "artist", it.name, it.name) }
            }
        }
    }.root
}
