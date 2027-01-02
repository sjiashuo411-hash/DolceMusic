package com.sjiashuo.dolcemusic

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * 长按多选时顶部出现的操作栏:已选数量 / 全选 / 添加到播放列表 / 删除 / 关闭。
 * 布局里需要有 selectionBar、selClose、selCount、selAll、selAdd、selDelete 这些 id。
 */
class SelectionBar(
    root: View,
    private val adapter: SongAdapter,
    private val onDelete: (List<Song>) -> Unit
) {
    private val bar: View = root.findViewById(R.id.selectionBar)
    private val count: TextView = root.findViewById(R.id.selCount)

    init {
        root.findViewById<View>(R.id.selClose).setOnClickListener { adapter.exitSelection() }
        root.findViewById<View>(R.id.selAll).setOnClickListener { adapter.selectAll() }
        root.findViewById<View>(R.id.selAdd).setOnClickListener {
            val songs = adapter.selectedSongs()
            if (songs.isNotEmpty()) {
                PlaylistUi.showAddDialog(root.context, songs.map { it.id }) { adapter.exitSelection() }
            }
        }
        root.findViewById<View>(R.id.selCustom).setOnClickListener {
            val songs = adapter.selectedSongs()
            if (songs.size == 1) {
                root.context.startActivity(android.content.Intent(root.context, EditSongActivity::class.java)
                    .putExtra("songId", songs[0].id))
                adapter.exitSelection()
            } else {
                Toast.makeText(root.context, R.string.custom_one_only, Toast.LENGTH_SHORT).show()
            }
        }
        root.findViewById<View>(R.id.selDelete).setOnClickListener {
            val songs = adapter.selectedSongs()
            if (songs.isNotEmpty()) onDelete(songs)
        }
        adapter.onSelectionChanged = { n -> update(n) }
        update(0)
    }

    private fun update(n: Int) {
        bar.visibility = if (adapter.selectionMode) View.VISIBLE else View.GONE
        count.text = bar.context.getString(R.string.selected_count, n)
    }
}

/** 从设备删除歌曲文件(Android 11+ 走系统删除确认弹窗) */
object SongDeleter {

    /**
     * 先弹应用内确认框,确认后:
     * - Android 11+: 用 MediaStore.createDeleteRequest 交给系统弹窗,[launcher] 收到 RESULT_OK 即删除成功
     * - Android 10: 直接删,遇到 RecoverableSecurityException 再走系统授权弹窗
     * - 更旧: 直接删,删完立刻回调 [onDeletedDirect]
     * 调用方需保存待删歌曲,系统弹窗确认后调用 [afterSystemDelete] 做清理。
     */
    fun confirmAndDelete(
        activity: Activity,
        songs: List<Song>,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        onDeletedDirect: (List<Song>) -> Unit
    ) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.delete_songs_title)
            .setMessage(activity.getString(R.string.delete_songs_desc, songs.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                when {
                    Build.VERSION.SDK_INT >= 30 -> {
                        val pending = MediaStore.createDeleteRequest(
                            activity.contentResolver, songs.map { it.uri }
                        )
                        launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                    }
                    Build.VERSION.SDK_INT == 29 -> {
                        try {
                            songs.forEach { activity.contentResolver.delete(it.uri, null, null) }
                            onDeletedDirect(songs)
                        } catch (e: RecoverableSecurityException) {
                            launcher.launch(
                                IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()
                            )
                        } catch (e: Exception) {
                            Toast.makeText(activity, R.string.delete_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                    else -> {
                        var ok = 0
                        songs.forEach {
                            try {
                                ok += activity.contentResolver.delete(it.uri, null, null)
                            } catch (e: Exception) {
                                // 单首失败不影响其余
                            }
                        }
                        if (ok > 0) onDeletedDirect(songs)
                        else Toast.makeText(activity, R.string.delete_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show().also { Fonts.applyDialog(it) }
    }

    /** 系统删除确认后:清掉播放列表/收藏里的残留,重新加载音乐库 */
    fun afterSystemDelete(c: Context, songs: List<Song>, done: () -> Unit) {
        val ids = songs.map { it.id }
        Playlists.purgeSongs(c, ids)
        Prefs.removeFavorites(c, ids)
        Toast.makeText(c, c.getString(R.string.songs_deleted, songs.size), Toast.LENGTH_SHORT).show()
        Thread {
            Library.load(c.applicationContext)
            android.os.Handler(android.os.Looper.getMainLooper()).post { done() }
        }.start()
    }
}
