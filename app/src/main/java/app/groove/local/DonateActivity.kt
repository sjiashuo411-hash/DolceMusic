package app.groove.local

import android.content.ContentValues
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.groove.local.databinding.ActivityDonateBinding

/**
 * 捐赠:微信支付 / 支付宝两个按钮,点击显示对应收款码。
 * 收款码图片放在 res/drawable-nodpi/donate_wechat.png 和 donate_alipay.png;
 * 图片还没放进去时显示占位提示,放好后重新打包即可。
 */
class DonateActivity : AppCompatActivity() {
    private lateinit var b: ActivityDonateBinding
    private var currentRes = 0
    private var currentName = ""

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityDonateBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.btnWechat.setOnClickListener { showQr("donate_wechat", getString(R.string.donate_wechat)) }
        b.btnAlipay.setOnClickListener { showQr("donate_alipay", getString(R.string.donate_alipay)) }
        b.btnSaveQr.setOnClickListener { saveQr() }
    }

    private fun showQr(resName: String, name: String) {
        currentName = name
        currentRes = resources.getIdentifier(resName, "drawable", packageName)
        b.qrTitle.text = name
        b.qrCard.visibility = View.VISIBLE
        if (currentRes != 0) {
            b.qrImage.setImageResource(currentRes)
            b.qrImage.visibility = View.VISIBLE
            b.qrMissing.visibility = View.GONE
            b.btnSaveQr.visibility = View.VISIBLE
        } else {
            b.qrImage.visibility = View.GONE
            b.qrMissing.visibility = View.VISIBLE
            b.btnSaveQr.visibility = View.GONE
        }
    }

    /** 把收款码存到相册,方便打开微信/支付宝扫一扫从相册选取 */
    private fun saveQr() {
        if (currentRes == 0) return
        try {
            val bmp = BitmapFactory.decodeResource(resources, currentRes) ?: throw Exception("decode")
            val fileName = "groove_donate_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GrooveLocal")
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("insert")
            contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            } ?: throw Exception("stream")
            Toast.makeText(this, R.string.donate_saved, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.donate_save_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
