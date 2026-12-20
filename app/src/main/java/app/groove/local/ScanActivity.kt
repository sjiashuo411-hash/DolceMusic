package app.groove.local

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityScanBinding

/** 扫描音乐:一键扫描手机内的歌曲,按扫描设置过滤后录入 */
class ScanActivity : AppCompatActivity() {
    private lateinit var b: ActivityScanBinding

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityScanBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_scan_settings) {
                startActivity(Intent(this, ScanSettingsActivity::class.java)); true
            } else false
        }
        b.scanButton.setOnClickListener {
            b.scanButton.isEnabled = false
            b.scanButton.text = getString(R.string.scanning)
            Thread {
                Library.load(applicationContext)
                val count = Library.songs.size
                Prefs.setScanDone(this, true)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    b.scanResult.visibility = View.VISIBLE
                    b.scanResult.text = getString(R.string.scan_done_count, count)
                    b.scanButton.postDelayed({ if (!isDestroyed) finish() }, 900)
                }
            }.start()
        }
    }
}
