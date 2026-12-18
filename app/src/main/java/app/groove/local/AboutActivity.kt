package app.groove.local

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityAboutBinding

class AboutActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivityAboutBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { null } ?: "1.0"
        b.version.text = getString(R.string.version_fmt, v)

        b.rowDouyin.setOnClickListener {
            open("https://m.douyin.com/share/user/MS4wLjABAAAAbLvrtDucfnKhhvgKSqhmLp4coO38Z6HR09w6Ggh7rDw")
        }
        b.rowBilibili.setOnClickListener {
            open("https://space.bilibili.com/1137412460")
        }
        b.rowGithub.setOnClickListener {
            open("https://github.com/sjiashuo411-hash/GrooveLocal")
        }
    }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }
}
