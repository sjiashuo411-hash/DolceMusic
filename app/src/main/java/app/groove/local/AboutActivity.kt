package app.groove.local

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityAboutBinding

class AboutActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivityAboutBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { null } ?: "1.0"
        b.version.text = getString(R.string.version_fmt, v)
    }
}
