package com.sjiashuo.dolcemusic

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class Song(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val track: Int, val uri: Uri, val fileName: String = "", val path: String? = null)
data class AlbumItem(val id: Long, val name: String, val artist: String, val songs: List<Song>)
data class ArtistItem(val name: String, val songs: List<Song>)

object Library {
    /** 每次 load 后 +1,界面靠它判断要不要刷新 */
    @Volatile var version = 0; private set
    @Volatile var songs: List<Song> = emptyList(); private set
    @Volatile var albums: List<AlbumItem> = emptyList(); private set
    @Volatile var artists: List<ArtistItem> = emptyList(); private set

    /**
     * 从 MediaStore 重新读取歌曲。查询失败(长时间后台后媒体库服务未就绪、
     * 权限被收回等)时保留旧数据并返回 false,不能把已有歌曲清空成空列表,
     * 否则界面会显示"歌曲全部消失",只能删后台重开。成功返回 true。
     */
    @Synchronized
    fun load(ctx: Context): Boolean {
        val coll = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        // 文件名和路径用来找同名的 .lrc 歌词和同文件夹封面
        val proj = if (Build.VERSION.SDK_INT >= 29) arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE
        ) else arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE
        )
        val list = ArrayList<Song>()
        val res = Prefs.localizedContext(ctx)
        val unknownArtist = res.getString(R.string.unknown_artist)
        val unknownAlbum = res.getString(R.string.unknown_album)
        val filterShort = Prefs.filterShort(ctx)
        val filterSmall = Prefs.filterSmall(ctx)
        val excluded = Prefs.excludedFolders(ctx)
        val custom = Prefs.customFolders(ctx)
        val cursor = try {
            ctx.contentResolver.query(coll, proj, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")
        } catch (e: Exception) {
            return false
        } ?: return false
        try {
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val fileName = c.getString(6) ?: ""
                var path = c.getString(7)
                if (path.isNullOrBlank() && Build.VERSION.SDK_INT >= 29 && fileName.isNotBlank()) {
                    val rel = c.getString(8)
                    if (!rel.isNullOrBlank()) {
                        path = android.os.Environment.getExternalStorageDirectory().absolutePath +
                            "/" + rel.trim('/') + "/" + fileName
                    }
                }
                val durIdx = if (Build.VERSION.SDK_INT >= 29) 9 else 8
                val duration = c.getLong(durIdx)
                val size = c.getLong(durIdx + 1)
                if (filterShort && duration in 1 until 60_000) continue
                if (filterSmall && size in 1 until 100 * 1024) continue
                val folder = path?.substringBeforeLast('/', "") ?: ""
                if (excluded.any { folder == it || folder.startsWith("$it/") }) continue
                if (custom.isNotEmpty() && custom.none { folder == it || folder.startsWith("$it/") }) continue
                list.add(Song(id, c.getString(1) ?: "", c.getString(2)?.takeIf { it != "<unknown>" } ?: unknownArtist,
                    c.getString(3) ?: unknownAlbum, c.getLong(4), c.getInt(5) % 1000, ContentUris.withAppendedId(coll, id),
                    fileName, path))
            }
        }
        } catch (e: Exception) {
            return false
        }
        // 自定义歌曲(用户改的歌名/歌手/专辑)覆盖显示,不改原文件
        val customized = list.map { CustomSongs.apply(ctx, it) }
        list.clear(); list.addAll(customized)
        // 收藏(星星)的歌默认排在前面,其余保持歌名顺序
        val favs = Prefs.favorites(ctx)
        songs = list.sortedByDescending { it.id in favs }
        albums = list.groupBy { it.albumId }.map { (id, l) -> AlbumItem(id, l[0].album, l[0].artist, l.sortedBy { it.track }) }.sortedBy { it.name.lowercase() }
        artists = list.groupBy { it.artist }.map { ArtistItem(it.key, it.value) }.sortedBy { it.name.lowercase() }
        version++
        return true
    }

    /** 星星收藏变化后重新排序:收藏在前,其余按歌名 */
    fun resortFavorites(ctx: Context) {
        val favs = Prefs.favorites(ctx)
        songs = songs.sortedWith(compareByDescending<Song> { it.id in favs }.thenBy { it.title.lowercase() })
    }
}