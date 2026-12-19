package app.groove.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton

/**
 * 液态玻璃水滴按钮(按青音液态玻璃参考图自行实现):
 * 正圆形镜片,内部是背后图片放大后的折射采样,边缘有亮色轮廓光和内阴影,
 * 顶部有弧形高光。没有背景图时退化为半透明玻璃。
 */
class GlassImageButton(ctx: Context, attrs: AttributeSet?) : AppCompatImageButton(ctx, attrs) {

    var glassEnabled: Boolean = false
        set(value) { field = value; invalidate() }

    private var backdrop: Bitmap? = null
    private val clipPath = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    fun setBackdrop(bitmap: Bitmap?) {
        backdrop = bitmap
        if (glassEnabled) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!glassEnabled) {
            super.onDraw(canvas)
            return
        }
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f - 1f
        if (r <= 0) { super.onDraw(canvas); return }

        // 镜片内部:背景图放大 1.25 倍采样,模拟折射;再罩一层淡淡的蓝灰
        clipPath.reset()
        clipPath.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)
        val bmp = backdrop
        if (bmp != null && !bmp.isRecycled) {
            val scale = maxOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height) * 1.25f
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val dst = RectF(cx - dw / 2, cy - dh / 2, cx + dw / 2, cy + dh / 2)
            paint.shader = null
            paint.alpha = 255
            canvas.drawBitmap(bmp, null, dst, paint)
        }
        paint.shader = LinearGradient(
            0f, cy - r, 0f, cy + r,
            intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(28, 160, 200, 230), Color.argb(55, 40, 70, 100)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // 顶部弧形高光
        paint.shader = LinearGradient(
            0f, cy - r, 0f, cy - r * 0.1f,
            Color.argb(120, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawOval(RectF(cx - r * 0.82f, cy - r * 0.96f, cx + r * 0.82f, cy - r * 0.05f), paint)
        paint.shader = null
        canvas.restore()

        // 内阴影环 + 亮色轮廓光
        rimPaint.strokeWidth = r * 0.10f
        rimPaint.color = Color.argb(45, 0, 20, 40)
        canvas.drawCircle(cx, cy, r - rimPaint.strokeWidth / 2, rimPaint)
        rimPaint.strokeWidth = maxOf(1.5f, r * 0.035f)
        rimPaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(cx, cy, r - rimPaint.strokeWidth / 2, rimPaint)
        // 左上高光弧
        rimPaint.strokeWidth = maxOf(2f, r * 0.05f)
        rimPaint.color = Color.argb(220, 255, 255, 255)
        rimPaint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(RectF(cx - r + 3, cy - r + 3, cx + r - 3, cy + r - 3), 150f, 95f, false, rimPaint)

        super.onDraw(canvas)
    }
}
