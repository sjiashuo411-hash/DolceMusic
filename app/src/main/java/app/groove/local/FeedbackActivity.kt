package app.groove.local

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityFeedbackBinding
import java.util.Locale

/** 反馈 Bug:自动读取手机设备信息,连同用户描述一起通过电子邮件发送 */
class FeedbackActivity : AppCompatActivity() {
    companion object {
        const val FEEDBACK_EMAIL = "sjiashuo411@163.com"
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val b = ActivityFeedbackBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        val info = deviceInfo()
        b.deviceInfo.text = info
        b.btnSend.setOnClickListener {
            val desc = b.input.text.toString().trim()
            val body = buildString {
                append(getString(R.string.feedback_body_desc)).append("\n")
                append(desc.ifEmpty { getString(R.string.feedback_body_empty) })
                append("\n\n----------------\n")
                append(info)
            }
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$FEEDBACK_EMAIL")
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.feedback_subject))
                putExtra(Intent.EXTRA_TEXT, body)
            }
            try {
                startActivity(Intent.createChooser(intent, getString(R.string.feedback_send)))
            } catch (e: Exception) {
                Toast.makeText(this, R.string.feedback_no_email_app, Toast.LENGTH_LONG).show()
            }
        }
        b.btnCopy.setOnClickListener {
            val desc = b.input.text.toString().trim()
            val text = "$FEEDBACK_EMAIL\n\n$desc\n\n----------------\n$info"
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("feedback", text))
            Toast.makeText(this, R.string.feedback_copied, Toast.LENGTH_SHORT).show()
        }
    }

    /** 设备信息(不含 IMEI、序列号等隐私标识) */
    private fun deviceInfo(): String {
        val pm = packageManager
        val version = try {
            val pi = pm.getPackageInfo(packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            "${pi.versionName} ($code)"
        } catch (e: Exception) {
            "?"
        }
        val dm = resources.displayMetrics
        val lang = when (Prefs.language()) {
            "system" -> getString(R.string.language_system)
            else -> Prefs.language()
        }
        return listOf(
            "App: Groove $version",
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Device: ${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL}",
            "Product: ${Build.PRODUCT} / ${Build.DEVICE}",
            "CPU: ${Build.SUPPORTED_ABIS.joinToString(", ")}",
            "Screen: ${dm.widthPixels}x${dm.heightPixels} @${dm.densityDpi}dpi",
            "Language: $lang / ${Locale.getDefault().toLanguageTag()}",
            "Night mode: ${Prefs.isNight(this)}",
            "Songs in library: ${Library.songs.size}"
        ).joinToString("\n")
    }
}
