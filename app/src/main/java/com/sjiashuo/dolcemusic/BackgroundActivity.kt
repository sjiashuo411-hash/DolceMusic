package com.sjiashuo.dolcemusic

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sjiashuo.dolcemusic.databinding.ActivityBackgroundBinding
import com.sjiashuo.dolcemusic.databinding.ItemBgBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors

/** 换背景:选择内置背景或从相册添加自定义图片(长按自定义图片可删除) */
class BackgroundActivity : BaseActivity() {
    private class Item(val key: String, val res: Int, val file: File?)

    private lateinit var b: ActivityBackgroundBinding
    private val items = ArrayList<Item>()
    private val thumbs = HashMap<String, Bitmap>()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private var selected = ""
    private val adapter = Adapter()

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val app = applicationContext
            pool.execute {
                val f = Backgrounds.addCustom(app, uri)
                main.post {
                    if (isDestroyed) return@post
                    if (f != null) { Backgrounds.select(this, Backgrounds.keyOf(f)); reload() }
                    else Toast.makeText(this, R.string.bg_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityBackgroundBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.list.layoutManager = GridLayoutManager(this, 4)
        b.list.adapter = adapter
        b.pick.setOnClickListener { picker.launch("image/*") }
        reload()
    }

    private fun reload() {
        items.clear()
        Backgrounds.builtin.forEachIndexed { i, r -> items += Item("builtin:$i", r, null) }
        Backgrounds.customs(this).forEach { items += Item(Backgrounds.keyOf(it), 0, it) }
        selected = Backgrounds.selected(this)
        adapter.notifyDataSetChanged()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private inner class Adapter : RecyclerView.Adapter<Adapter.H>() {
        inner class H(val v: ItemBgBinding) : RecyclerView.ViewHolder(v.root)

        override fun onCreateViewHolder(p: ViewGroup, t: Int) = H(ItemBgBinding.inflate(LayoutInflater.from(p.context), p, false))
        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: H, pos: Int) {
        Fonts.apply(h.itemView)
            val item = items[pos]
            val cell = (resources.displayMetrics.widthPixels - dp(8)) / 4
            h.v.root.layoutParams.height = ((cell - dp(8)) * 1.6f).toInt()
            h.v.check.visibility = if (item.key == selected) View.VISIBLE else View.GONE

            h.v.thumb.tag = item.key
            val cached = thumbs[item.key]
            if (cached != null) h.v.thumb.setImageBitmap(cached) else {
                h.v.thumb.setImageDrawable(null)
                val res = resources
                pool.execute {
                    val bmp = try {
                        Backgrounds.decodeSampled({ if (item.file != null) FileInputStream(item.file) else res.openRawResource(item.res) }, 480)
                    } catch (e: Throwable) { null } ?: return@execute
                    main.post { thumbs[item.key] = bmp; if (h.v.thumb.tag == item.key) h.v.thumb.setImageBitmap(bmp) }
                }
            }

            h.v.root.setOnClickListener {
                Backgrounds.select(this@BackgroundActivity, items[h.bindingAdapterPosition].key)
                selected = Backgrounds.selected(this@BackgroundActivity)
                notifyDataSetChanged()
            }
            h.v.root.setOnLongClickListener {
                val item = items[h.bindingAdapterPosition]
                if (item.key == "builtin:2") {
                    // 彩蛋:EVEAIC
                    MaterialAlertDialogBuilder(this@BackgroundActivity)
                        .setTitle("EVEAIC")
                        .setMessage("01010011011001010110001101110101011100100110010100100000010000110110111101101110011101000110000101101001011011100010000001010000011100100110111101110100011001010110001101110100")
                        .setPositiveButton(R.string.scp_website) { _, _ ->
                            runCatching {
                                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://scp-wiki-cn.wikidot.com/a-semi-comprehensive-list-of-foundation-bots")))
                            }
                        }
                        .setNeutralButton(R.string.eve_video) { _, _ ->
                            runCatching {
                                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://m.bilibili.com/video/BV1qFNoz7EKD")))
                            }
                        }
                        .setNegativeButton(R.string.close, null)
                        .show().also { Fonts.applyDialog(it) }
                    return@setOnLongClickListener true
                }
                val f = item.file ?: return@setOnLongClickListener false
                MaterialAlertDialogBuilder(this@BackgroundActivity).setTitle(R.string.bg_delete_title)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        val wasSelected = Backgrounds.keyOf(f) == Backgrounds.selected(this@BackgroundActivity)
                        Backgrounds.delete(this@BackgroundActivity, f); thumbs.remove(Backgrounds.keyOf(f))
                        if (wasSelected) Backgrounds.select(this@BackgroundActivity, "builtin:0")
                        reload()
                    }
                    .setNegativeButton(R.string.cancel, null).show().also { Fonts.applyDialog(it) }
                true
            }
        }
    }
}
