package app.groove.local

import android.graphics.Outline
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.recyclerview.widget.RecyclerView
import app.groove.local.databinding.ItemAlbumBinding
import app.groove.local.databinding.ItemArtistBinding
import app.groove.local.databinding.ItemSongBinding

class SongAdapter(private val items: List<Song>, private val onClick: (Int) -> Unit) : RecyclerView.Adapter<SongAdapter.VH>() {
    class VH(val b: ItemSongBinding) : RecyclerView.ViewHolder(b.root)
    var currentId: String? = null
        set(v) { if (field != v) { field = v; notifyDataSetChanged() } }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(ItemSongBinding.inflate(LayoutInflater.from(p.context), p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        val s = items[i]
        h.b.title.text = s.title
        h.b.title.setTextColor(if (s.id.toString() == currentId) h.itemView.context.getColor(R.color.theme) else h.itemView.context.getColor(R.color.text_primary))
        h.b.sub.text = "${s.artist} · ${s.album}"
        h.itemView.setOnClickListener { onClick(h.bindingAdapterPosition) }
    }
}

class AlbumAdapter(private val items: List<AlbumItem>, private val onClick: (AlbumItem) -> Unit) : RecyclerView.Adapter<AlbumAdapter.VH>() {
    class VH(val b: ItemAlbumBinding) : RecyclerView.ViewHolder(b.root)
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(ItemAlbumBinding.inflate(LayoutInflater.from(p.context), p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        val a = items[i]
        h.b.title.text = a.name; h.b.sub.text = a.artist
        ArtLoader.load(h.b.art, a.songs[0], 400)
        h.itemView.setOnClickListener { onClick(a) }
    }
}

class ArtistAdapter(private val items: List<ArtistItem>, private val onClick: (ArtistItem) -> Unit) : RecyclerView.Adapter<ArtistAdapter.VH>() {
    class VH(val b: ItemArtistBinding) : RecyclerView.ViewHolder(b.root)
    override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
        val h = VH(ItemArtistBinding.inflate(LayoutInflater.from(p.context), p, false))
        h.b.art.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height) }
        h.b.art.clipToOutline = true
        return h
    }
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        val a = items[i]
        h.b.title.text = a.name
        h.b.sub.text = h.itemView.context.getString(R.string.song_count, a.songs.size)
        ArtLoader.load(h.b.art, a.songs[0], 160, R.drawable.ic_missing_artist_art_circle)
        h.itemView.setOnClickListener { onClick(a) }
    }
}
