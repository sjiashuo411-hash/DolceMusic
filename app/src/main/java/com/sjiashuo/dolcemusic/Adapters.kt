package com.sjiashuo.dolcemusic

import android.graphics.Outline
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.recyclerview.widget.RecyclerView
import com.sjiashuo.dolcemusic.databinding.ItemAlbumBinding
import com.sjiashuo.dolcemusic.databinding.ItemArtistBinding
import com.sjiashuo.dolcemusic.databinding.ItemPlaylistBinding
import com.sjiashuo.dolcemusic.databinding.ItemSongBinding

/**
 * 歌曲列表:右侧星星收藏(收藏的歌排在前面),长按进入多选。
 * [onClick] 的下标对应 [items] 当前顺序;多选状态变化通过 [onSelectionChanged] 通知顶部操作栏。
 */
class SongAdapter(
    items: List<Song>,
    private val enableSelection: Boolean = true,
    private val onFavoriteToggled: ((Song, Boolean) -> Unit)? = null,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<SongAdapter.VH>() {
    class VH(val b: ItemSongBinding) : RecyclerView.ViewHolder(b.root)

    val items: MutableList<Song> = ArrayList(items)
    var currentId: String? = null
        set(v) { if (field != v) { field = v; notifyDataSetChanged() } }

    var selectionMode = false
        private set
    private val selectedIds = LinkedHashSet<Long>()
    var onSelectionChanged: ((Int) -> Unit)? = null

    fun selectedSongs(): List<Song> = items.filter { it.id in selectedIds }

    fun selectAll() {
        selectedIds.addAll(items.map { it.id })
        notifyDataSetChanged()
        onSelectionChanged?.invoke(selectedIds.size)
    }

    fun exitSelection() {
        if (!selectionMode) return
        selectionMode = false
        selectedIds.clear()
        notifyDataSetChanged()
        onSelectionChanged?.invoke(0)
    }

    fun updateItems(newItems: List<Song>) {
        items.clear()
        items.addAll(newItems)
        selectedIds.retainAll(items.map { it.id }.toSet())
        if (selectionMode && selectedIds.isEmpty()) selectionMode = false
        notifyDataSetChanged()
        onSelectionChanged?.invoke(selectedIds.size)
    }

    /** 收藏的歌排到前面,其余按歌名 */
    fun resortFavorites(c: android.content.Context) {
        val favs = Prefs.favorites(c)
        items.sortWith(compareByDescending<Song> { it.id in favs }.thenBy { it.title.lowercase() })
        notifyDataSetChanged()
    }

    private fun toggleSelected(s: Song) {
        if (!selectedIds.remove(s.id)) selectedIds.add(s.id)
        notifyDataSetChanged()
        onSelectionChanged?.invoke(selectedIds.size)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(ItemSongBinding.inflate(LayoutInflater.from(p.context), p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        Fonts.apply(h.itemView)
        val s = items[i]
        val ctx = h.itemView.context
        h.b.title.text = s.title
        h.b.title.setTextColor(Prefs.themeColor(ctx, if (s.id.toString() == currentId) R.attr.dolceAccent else R.attr.dolceTextPrimary))
        h.b.sub.text = "${s.artist} · ${s.album}"

        val selected = s.id in selectedIds
        h.itemView.setBackgroundColor(if (selectionMode && selected) Prefs.themeColor(ctx, R.attr.dolceSelectionBg) else android.graphics.Color.TRANSPARENT)
        h.b.check.visibility = if (selectionMode) View.VISIBLE else View.GONE
        h.b.check.setImageResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_circle_outline)
        h.b.check.setColorFilter(Prefs.themeColor(ctx, if (selected) R.attr.dolceAccent else R.attr.dolceTextSecondary))

        val fav = Prefs.isFavorite(ctx, s.id)
        h.b.star.visibility = if (selectionMode) View.GONE else View.VISIBLE
        h.b.star.setImageResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_border)
        h.b.star.setColorFilter(Prefs.themeColor(ctx, if (fav) R.attr.dolceAccent else R.attr.dolceTextSecondary))
        h.b.star.contentDescription = ctx.getString(if (fav) R.string.unfavorite else R.string.favorite)
        h.b.star.setOnClickListener {
            val nowFav = Prefs.toggleFavorite(ctx, s.id)
            Library.resortFavorites(ctx)
            onFavoriteToggled?.invoke(s, nowFav)
            notifyDataSetChanged()
        }

        h.itemView.setOnClickListener {
            val pos = h.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
            if (selectionMode) toggleSelected(items[pos]) else onClick(pos)
        }
        h.itemView.setOnLongClickListener {
            if (!enableSelection) return@setOnLongClickListener false
            val pos = h.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION) return@setOnLongClickListener false
            if (!selectionMode) {
                selectionMode = true
                selectedIds.add(items[pos].id)
                notifyDataSetChanged()
                onSelectionChanged?.invoke(selectedIds.size)
            } else {
                toggleSelected(items[pos])
            }
            true
        }
    }
}

class PlaylistAdapter(
    items: List<Playlist>,
    private val onClick: (Playlist) -> Unit,
    private val onLongClick: (Playlist) -> Unit
) : RecyclerView.Adapter<PlaylistAdapter.VH>() {
    class VH(val b: ItemPlaylistBinding) : RecyclerView.ViewHolder(b.root)

    private val items: MutableList<Playlist> = ArrayList(items)

    fun updateItems(newItems: List<Playlist>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(ItemPlaylistBinding.inflate(LayoutInflater.from(p.context), p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        Fonts.apply(h.itemView)
        val p = items[i]
        val ctx = h.itemView.context
        val songs = Playlists.songsOf(ctx, p)
        h.b.title.text = p.name
        h.b.sub.text = ctx.getString(R.string.song_count, songs.size)
        if (songs.isNotEmpty()) ArtLoader.load(h.b.art, songs[0], 160)
        else h.b.art.setImageResource(R.drawable.ic_playlist)
        h.itemView.setOnClickListener {
            val pos = h.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onClick(items[pos])
        }
        h.itemView.setOnLongClickListener {
            val pos = h.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onLongClick(items[pos])
            true
        }
    }
}

class AlbumAdapter(private var items: List<AlbumItem>, private val onClick: (AlbumItem) -> Unit) : RecyclerView.Adapter<AlbumAdapter.VH>() {
    class VH(val b: ItemAlbumBinding) : RecyclerView.ViewHolder(b.root)
    fun updateItems(newItems: List<AlbumItem>) { items = newItems; notifyDataSetChanged() }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(ItemAlbumBinding.inflate(LayoutInflater.from(p.context), p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        Fonts.apply(h.itemView)
        val a = items[i]
        h.b.title.text = a.name; h.b.sub.text = a.artist
        ArtLoader.load(h.b.art, a.songs[0], 400)
        h.itemView.setOnClickListener { onClick(a) }
    }
}

class ArtistAdapter(private var items: List<ArtistItem>, private val onClick: (ArtistItem) -> Unit) : RecyclerView.Adapter<ArtistAdapter.VH>() {
    class VH(val b: ItemArtistBinding) : RecyclerView.ViewHolder(b.root)
    fun updateItems(newItems: List<ArtistItem>) { items = newItems; notifyDataSetChanged() }
    override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
        val h = VH(ItemArtistBinding.inflate(LayoutInflater.from(p.context), p, false))
        h.b.art.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height) }
        h.b.art.clipToOutline = true
        return h
    }
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        Fonts.apply(h.itemView)
        val a = items[i]
        h.b.title.text = a.name
        h.b.sub.text = h.itemView.context.getString(R.string.song_count, a.songs.size)
        ArtLoader.load(h.b.art, a.songs[0], 160, R.drawable.ic_missing_artist_art_circle)
        h.itemView.setOnClickListener { onClick(a) }
    }
}
