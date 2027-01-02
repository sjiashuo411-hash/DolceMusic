package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject
import java.io.File

/** 自定义歌曲:用户改的歌名/歌手/专辑/封面,只存在应用内,不改原文件 */
object CustomSongs {
    private fun all(c: Context): JSONObject =
        try { JSONObject(Prefs.sp(c).getString("custom_songs", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    fun get(c: Context, id: Long): JSONObject? = all(c).optJSONObject(id.toString())

    fun save(c: Context, id: Long, title: String, artist: String, album: String) {
        val root = all(c)
        root.put(id.toString(), JSONObject().put("title", title).put("artist", artist).put("album", album))
        Prefs.sp(c).edit().putString("custom_songs", root.toString()).apply()
    }

    fun reset(c: Context, id: Long) {
        val root = all(c); root.remove(id.toString())
        Prefs.sp(c).edit().putString("custom_songs", root.toString()).apply()
        coverFile(c, id).delete()
    }

    fun coverFile(c: Context, id: Long) = File(File(c.filesDir, "custom_covers").apply { mkdirs() }, "$id.img")

    fun apply(c: Context, s: Song): Song {
        val o = get(c, s.id) ?: return s
        return s.copy(
            title = o.optString("title").ifBlank { s.title },
            artist = o.optString("artist").ifBlank { s.artist },
            album = o.optString("album").ifBlank { s.album }
        )
    }
}

/** 长按歌曲 -> 自定义:改封面图片、歌名、歌手、专辑 */
class EditSongActivity : BaseActivity() {
    private var songId = -1L
    private lateinit var cover: ImageView
    private var pickedCover: Uri? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedCover = uri; cover.setImageURI(uri) }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        songId = intent.getLongExtra("songId", -1L)
        val song = Library.songs.firstOrNull { it.id == songId }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad)
            setBackgroundColor(Prefs.themeColor(this@EditSongActivity, R.attr.dolceBg))
        }
        root.addView(TextView(this).apply {
            text = getString(R.string.custom_song); textSize = 22f
            setTextColor(Prefs.themeColor(this@EditSongActivity, R.attr.dolceTextPrimary))
        })
        cover = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, (220 * resources.displayMetrics.density).toInt())
                .apply { topMargin = pad }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener { pickImage.launch(arrayOf("image/*")) }
        }
        val cf = CustomSongs.coverFile(this, songId)
        if (cf.exists()) cover.setImageBitmap(BitmapFactory.decodeFile(cf.path))
        else if (song != null) ArtLoader.load(cover, song, 512)
        root.addView(cover)
        root.addView(TextView(this).apply {
            text = getString(R.string.custom_cover_hint); textSize = 13f
            setTextColor(Prefs.themeColor(this@EditSongActivity, R.attr.dolceTextSecondary))
        })
        fun field(label: Int, value: String): EditText {
            root.addView(TextView(this).apply {
                text = getString(label); textSize = 14f
                setPadding(0, pad, 0, 0)
                setTextColor(Prefs.themeColor(this@EditSongActivity, R.attr.dolceTextSecondary))
            })
            val e = EditText(this).apply { setText(value); setSingleLine(true) }
            root.addView(e); return e
        }
        val titleE = field(R.string.custom_title, song?.title ?: "")
        val artistE = field(R.string.custom_artist, song?.artist ?: "")
        val albumE = field(R.string.custom_album, song?.album ?: "")
        root.addView(Button(this).apply {
            text = getString(R.string.save)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = pad }
            setOnClickListener {
                CustomSongs.save(this@EditSongActivity, songId,
                    titleE.text.toString().trim(), artistE.text.toString().trim(), albumE.text.toString().trim())
                pickedCover?.let { uri ->
                    try {
                        contentResolver.openInputStream(uri)?.use { input ->
                            CustomSongs.coverFile(this@EditSongActivity, songId).outputStream().use { input.copyTo(it) }
                        }
                    } catch (e: Exception) { }
                }
                Thread { Library.load(applicationContext) }.start()
                Toast.makeText(this@EditSongActivity, R.string.custom_saved, Toast.LENGTH_SHORT).show()
                finish()
            }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.custom_reset)
            setOnClickListener {
                CustomSongs.reset(this@EditSongActivity, songId)
                Thread { Library.load(applicationContext) }.start()
                Toast.makeText(this@EditSongActivity, R.string.custom_saved, Toast.LENGTH_SHORT).show()
                finish()
            }
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }
}
