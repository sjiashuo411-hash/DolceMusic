package app.groove.local

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * 下雪效果:全屏透明覆盖层,雪花缓慢飘落并左右摆动。
 * 不拦截触摸,放在播放页最上层也不会挡住按钮。
 * 显示/隐藏由 NowPlayingActivity 根据 Prefs.isSnow() 控制。
 */
class SnowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Flake(
        var x: Float,
        var y: Float,
        val r: Float,
        val speed: Float,
        var phase: Float,
        val alpha: Int
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val flakes = ArrayList<Flake>()
    private var lastNs = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        flakes.clear()
        val count = (w / 12).coerceIn(60, 140)
        repeat(count) {
            flakes.add(
                Flake(
                    x = Random.nextFloat() * w,
                    y = Random.nextFloat() * h,
                    r = (1f + Random.nextFloat() * 2.5f) * density,
                    speed = (35f + Random.nextFloat() * 65f) * density,
                    phase = Random.nextFloat() * 6.283f,
                    alpha = 120 + Random.nextInt(136)
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0 || flakes.isEmpty()) return

        val now = System.nanoTime()
        val dt = if (lastNs == 0L) 0.016f
            else ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNs = now
        val drift = 14f * resources.displayMetrics.density

        for (flake in flakes) {
            flake.y += flake.speed * dt
            flake.phase += dt * 1.5f
            flake.x += sin(flake.phase) * drift * dt

            if (flake.y - flake.r > height) {
                flake.y = -flake.r
                flake.x = Random.nextFloat() * width
            }
            if (flake.x < -flake.r) flake.x = width + flake.r
            if (flake.x > width + flake.r) flake.x = -flake.r

            paint.alpha = flake.alpha
            canvas.drawCircle(flake.x, flake.y, flake.r, paint)
        }

        if (isShown) postInvalidateOnAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        lastNs = 0L
        if (visibility == VISIBLE) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastNs = 0L
        if (isShown) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        lastNs = 0L
        super.onDetachedFromWindow()
    }
}
