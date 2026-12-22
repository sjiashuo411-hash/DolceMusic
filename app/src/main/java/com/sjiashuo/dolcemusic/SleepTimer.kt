package com.sjiashuo.dolcemusic

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.ceil

object SleepTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var task: Runnable? = null
    private var endAt = 0L

    val active get() = task != null && endAt > SystemClock.elapsedRealtime()
    private fun remainingMinutes() = ceil((endAt - SystemClock.elapsedRealtime()) / 60000.0).toInt().coerceAtLeast(1)

    fun start(ctx: Context, minutes: Int) {
        cancel()
        val app = ctx.applicationContext
        endAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        val t = Runnable { task = null; endAt = 0L; PlayerConnection.whenReady(app) { it.pause() } }
        task = t
        handler.postDelayed(t, minutes * 60_000L)
        Toast.makeText(app, Prefs.localizedContext(app).getString(R.string.sleep_set, minutes), Toast.LENGTH_SHORT).show()
    }

    fun cancel() {
        task?.let { handler.removeCallbacks(it) }
        task = null; endAt = 0L
    }

    fun showDialog(a: Activity) {
        val presets = intArrayOf(15, 30, 45, 60, 90)
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        if (active) {
            labels += a.getString(R.string.sleep_off)
            actions += { cancel(); Toast.makeText(a, R.string.sleep_cancelled, Toast.LENGTH_SHORT).show() }
        }
        presets.forEach { m -> labels += a.getString(R.string.sleep_minutes, m); actions += { start(a, m) } }
        labels += a.getString(R.string.sleep_custom); actions += { custom(a) }

        // 已设置定时时,把剩余时间放进标题(setMessage 与 setItems 不能同时使用)
        val title = if (active) a.getString(R.string.sleep_timer) + " · " + a.getString(R.string.sleep_remaining, remainingMinutes())
                    else a.getString(R.string.sleep_timer)
        val b = MaterialAlertDialogBuilder(a).setTitle(title)
        b.setItems(labels.toTypedArray()) { _, i -> actions[i]() }.show().also { Fonts.applyDialog(it) }
    }

    private fun custom(a: Activity) {
        val input = EditText(a).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = a.getString(R.string.sleep_custom_hint) }
        val pad = (24 * a.resources.displayMetrics.density).toInt()
        val box = FrameLayout(a).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        MaterialAlertDialogBuilder(a).setTitle(R.string.sleep_custom).setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                val m = input.text.toString().toIntOrNull()
                if (m != null && m in 1..720) start(a, m) else Toast.makeText(a, R.string.sleep_invalid, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null).show().also { Fonts.applyDialog(it) }
    }
}
