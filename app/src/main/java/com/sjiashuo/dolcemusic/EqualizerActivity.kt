package com.sjiashuo.dolcemusic

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.sjiashuo.dolcemusic.databinding.ActivityEqualizerBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class EqualizerActivity : BaseActivity() {
    private lateinit var b: ActivityEqualizerBinding
    private val seeks = ArrayList<SeekBar>()
    private val labels = ArrayList<TextView>()
    private var minLevel = 0

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityEqualizerBinding.inflate(layoutInflater); setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.status.setText(R.string.eq_loading)
        // 连接播放服务即可保证 audio session 已创建,均衡器已挂载
        PlayerConnection.whenReady(this) { if (!isDestroyed) setup() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun setup() {
        val e = EqEngine.equalizer
        if (e == null) { b.status.setText(R.string.eq_unsupported); return }
        b.status.visibility = View.GONE; b.controls.visibility = View.VISIBLE
        minLevel = e.bandLevelRange[0].toInt()
        val range = e.bandLevelRange[1].toInt() - minLevel

        b.switchEq.isChecked = EqEngine.enabled
        b.switchEq.setOnCheckedChangeListener { _, on -> EqEngine.enabled = on; updateEnabled() }

        b.bands.removeAllViews(); seeks.clear(); labels.clear()
        val levels = EqEngine.levels()
        for (i in levels.indices) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val freq = TextView(this).apply {
                text = freqText(e.getCenterFreq(i.toShort()))
                setTextColor(Prefs.themeColor(this@EqualizerActivity, R.attr.dolceTextSecondary)); textSize = 13f; minWidth = dp(64)
            }
            val sb = SeekBar(this).apply { max = range; progress = levels[i] - minLevel }
            val value = TextView(this).apply {
                setTextColor(Prefs.themeColor(this@EqualizerActivity, R.attr.dolceTextSecondary)); textSize = 13f; minWidth = dp(56); gravity = Gravity.END
            }
            value.text = dbText(levels[i])
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sk: SeekBar, p: Int, fromUser: Boolean) {
                    value.text = dbText(p + minLevel)
                    if (fromUser) { EqEngine.setBand(i, p + minLevel); updatePreset() }
                }
                override fun onStartTrackingTouch(sk: SeekBar) {}
                override fun onStopTrackingTouch(sk: SeekBar) {}
            })
            row.addView(freq); row.addView(sb, LinearLayout.LayoutParams(0, dp(48), 1f)); row.addView(value)
            b.bands.addView(row)
            seeks += sb; labels += value
        }

        b.btnPreset.setOnClickListener {
            val n = e.numberOfPresets.toInt()
            val names = Array(n) { displayPresetName(e.getPresetName(it.toShort())) }
            MaterialAlertDialogBuilder(this).setTitle(R.string.eq_choose_preset)
                .setItems(names) { _, i -> EqEngine.usePreset(i); refreshBands(); updatePreset() }.show().also { Fonts.applyDialog(it) }
        }
        b.btnReset.setOnClickListener { EqEngine.reset(); refreshBands(); updatePreset() }
        updatePreset(); updateEnabled()
    }

    private fun refreshBands() {
        val lv = EqEngine.levels()
        for (i in lv.indices) { seeks[i].progress = lv[i] - minLevel; labels[i].text = dbText(lv[i]) }
    }

    private fun updatePreset() {
        val name = EqEngine.presetName.ifEmpty { getString(R.string.eq_custom) }
        b.btnPreset.text = getString(R.string.eq_preset, displayPresetName(name))
    }

    /** 系统均衡器预设名是英文的,按应用所选语言显示;不认识的原样显示 */
    private fun displayPresetName(name: String): String = when (name.lowercase()) {
        "normal" -> getString(R.string.preset_normal)
        "classical" -> getString(R.string.preset_classical)
        "dance" -> getString(R.string.preset_dance)
        "flat" -> getString(R.string.preset_flat)
        "folk" -> getString(R.string.preset_folk)
        "heavy metal" -> getString(R.string.preset_heavy_metal)
        "hip hop" -> getString(R.string.preset_hip_hop)
        "jazz" -> getString(R.string.preset_jazz)
        "pop" -> getString(R.string.preset_pop)
        "rock" -> getString(R.string.preset_rock)
        else -> name
    }

    private fun updateEnabled() {
        val on = b.switchEq.isChecked
        seeks.forEach { it.isEnabled = on }
        b.bands.alpha = if (on) 1f else 0.4f
    }

    private fun freqText(milliHz: Int): String {
        val hz = milliHz / 1000.0
        return if (hz >= 1000) "%s kHz".format((hz / 1000).let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(it) }) else "%d Hz".format(hz.toInt())
    }

    private fun dbText(mB: Int): String {
        val db = mB / 100.0
        return (if (db > 0) "+" else "") + (if (db % 1.0 == 0.0) db.toInt().toString() else "%.1f".format(db)) + " dB"
    }
}
