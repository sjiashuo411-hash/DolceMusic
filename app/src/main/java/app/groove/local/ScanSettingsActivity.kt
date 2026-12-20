package app.groove.local

import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityScanSettingsBinding

/** 扫描设置:过滤短歌/小文件、不扫描的文件夹、自定义扫描文件夹 */
class ScanSettingsActivity : AppCompatActivity() {
    private lateinit var b: ActivityScanSettingsBinding
    private var pickingExcluded = true

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = uri?.let { treeUriToPath(it) } ?: return@registerForActivityResult
        if (pickingExcluded) {
            Prefs.setExcludedFolders(this, Prefs.excludedFolders(this) + path)
        } else {
            Prefs.setCustomFolders(this, Prefs.customFolders(this) + path)
        }
        refreshSummaries()
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityScanSettingsBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.switchFilterShort.isChecked = Prefs.filterShort(this)
        b.switchFilterShort.setOnCheckedChangeListener { _, on -> Prefs.setFilterShort(this, on) }
        b.rowFilterShort.setOnClickListener { b.switchFilterShort.toggle() }
        b.switchFilterSmall.isChecked = Prefs.filterSmall(this)
        b.switchFilterSmall.setOnCheckedChangeListener { _, on -> Prefs.setFilterSmall(this, on) }
        b.rowFilterSmall.setOnClickListener { b.switchFilterSmall.toggle() }
        b.rowExcluded.setOnClickListener { folderMenu(excluded = true) }
        b.rowCustom.setOnClickListener { folderMenu(excluded = false) }
        refreshSummaries()
    }

    private fun refreshSummaries() {
        val ex = Prefs.excludedFolders(this)
        b.excludedSummary.text = if (ex.isEmpty()) getString(R.string.scan_none) else ex.joinToString("\n")
        val cu = Prefs.customFolders(this)
        b.customSummary.text = if (cu.isEmpty()) getString(R.string.scan_all_folders) else cu.joinToString("\n")
    }

    private fun folderMenu(excluded: Boolean) {
        val folders = (if (excluded) Prefs.excludedFolders(this) else Prefs.customFolders(this)).toList()
        val items = (listOf(getString(R.string.scan_add_folder)) + folders.map { getString(R.string.scan_remove_folder, it) }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(if (excluded) R.string.scan_excluded else R.string.scan_custom_folder)
            .setItems(items) { _, which ->
                if (which == 0) {
                    pickingExcluded = excluded
                    pickFolder.launch(null)
                } else {
                    val remove = folders[which - 1]
                    if (excluded) Prefs.setExcludedFolders(this, Prefs.excludedFolders(this) - remove)
                    else Prefs.setCustomFolders(this, Prefs.customFolders(this) - remove)
                    refreshSummaries()
                }
            }
            .show()
    }

    /** SAF 文件夹 Uri 转真实路径(主存储) */
    private fun treeUriToPath(uri: Uri): String? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val parts = docId.split(":", limit = 2)
            if (parts[0] == "primary") {
                val rel = parts.getOrElse(1) { "" }
                Environment.getExternalStorageDirectory().absolutePath + if (rel.isBlank()) "" else "/$rel"
            } else null
        } catch (e: Exception) { null }
    }
}
