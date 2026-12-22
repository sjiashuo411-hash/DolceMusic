package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** 飘雪效果:不拦截触摸,不可见时自动停止动画 */
class SnowView(c: Context, a: AttributeSet?) : View(c, a) {
    private class Flake(var baseX: Float, var y: Float, val r: Float, val speed: Float, val amp: Float, val sway: Float, var phase: Float, val alpha: Int)

    private val flakes = ArrayList<Flake>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val dp = resources.displayMetrics.density
    private var last = 0L

    private fun newFlake(w: Int, h: Int, anywhere: Boolean): Flake {
        val size = 1.2f + Random.nextFloat() * 2.8f              // 半径 1.2~4 dp
        return Flake(
            baseX = Random.nextFloat() * w,
            y = if (anywhere) Random.nextFloat() * h else -size * dp * 2,
            r = size * dp,
            speed = (30f + size * 14f + Random.nextFloat() * 25f) * dp,   // 越大的雪花落得越快
            amp = (8f + Random.nextFloat() * 22f) * dp,
            sway = 0.5f + Random.nextFloat() * 1.0f,
            phase = Random.nextFloat() * 6.28f,
            alpha = (120 + size * 30f + Random.nextFloat() * 20f).toInt().coerceAtMost(255),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        flakes.clear()
        if (w <= 0 || h <= 0) return
        val n = (w * h / (dp * dp * 9000f)).toInt().coerceIn(40, 130)
        repeat(n) { flakes += newFlake(w, h, true) }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) { last = 0L; invalidate() }
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 16L else min(now - last, 50L)
        last = now
        val sec = dt / 1000f
        for (i in flakes.indices) {
            val f = flakes[i]
            f.y += f.speed * sec
            f.phase += f.sway * sec
            if (f.y - f.r > height) { flakes[i] = newFlake(width, height, false); continue }
            paint.alpha = f.alpha
            canvas.drawCircle(f.baseX + sin(f.phase) * f.amp, f.y, f.r, paint)
        }
        postInvalidateOnAnimation()   // 控件被设为 GONE 后不再绘制,循环自然停止
    }
}
