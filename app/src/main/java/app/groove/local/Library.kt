package app.groove.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class Song(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val track: Int, val uri: Uri)
data class AlbumItem(val id: Long, val name: String, val artist: String, val songs: List<Song>)
data class ArtistItem(val name: String, val songs: List<Song>)

object Library {
    var songs: List<Song> = emptyList(); private set
    var albums: List<AlbumItem> = emptyList(); private set
    var artists: List<ArtistItem> = emptyList(); private set

    fun load(ctx: Context) {
        val coll = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.TRACK
        )
        val list = ArrayList<Song>()
        val res = Prefs.localizedContext(ctx)
        val unknownArtist = res.getString(R.string.unknown_artist)
        val unknownAlbum = res.getString(R.string.unknown_album)
        ctx.contentResolver.query(coll, proj, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                list.add(Song(id, c.getString(1) ?: "", c.getString(2)?.takeIf { it != "<unknown>" } ?: unknownArtist,
                    c.getString(3) ?: unknownAlbum, c.getLong(4), c.getInt(5) % 1000, ContentUris.withAppendedId(coll, id)))
            }
        }
        albums = list.groupBy { it.albumId }.map { (id, l) -> AlbumItem(id, l[0].album, l[0].artist, l.sortedBy { it.track }) }.sortedBy { it.name.lowercase() }
        artists = list.groupBy { it.artist }.map { ArtistItem(it.key, it.value) }.sortedBy { it.name.lowercase() }
        songs = list
    }
}