package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.*
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi

/** 液态玻璃底:Android 12+ 实时模糊,13+ 加边缘折射和高光,旧系统为半透明底色 */
class GlassView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val dp = resources.displayMetrics.density
    private val node by lazy { if (Build.VERSION.SDK_INT >= 31) RenderNode("glass") else null }
    private val scroll = ViewTreeObserver.OnScrollChangedListener { invalidate() }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp; color = 0x55FFFFFF }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnScrollChangedListener(scroll) }
    override fun onDetachedFromWindow() { viewTreeObserver.removeOnScrollChangedListener(scroll); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) {
            drawGlass(canvas)
            canvas.drawColor(0x66000000)
        } else canvas.drawColor(0xE6222228.toInt())
        val r = height / 2f
        canvas.drawRoundRect(dp / 2, dp / 2, width - dp / 2, height - dp / 2, r, r, rim)
    }

    @RequiresApi(31)
    private fun drawGlass(canvas: Canvas) {
        val player = parent?.parent as? View ?: return      // MiniPlayerView
        val page = player.parent as? ViewGroup ?: return
        val n = node ?: return
        n.setPosition(0, 0, width, height)
        val card = parent as View
        val c = n.beginRecording()
        try {
            c.translate(-(player.left + card.left).toFloat(), -(player.top + card.top).toFloat())
            page.background?.draw(c)
            for (i in 0 until page.indexOfChild(player)) {
                val v = page.getChildAt(i)
                if (v.visibility != VISIBLE) continue
                c.save(); c.translate(v.left.toFloat(), v.top.toFloat()); v.draw(c); c.restore()
            }
        } finally { n.endRecording() }
        val blur = RenderEffect.createBlurEffect(8 * dp, 8 * dp, Shader.TileMode.CLAMP)
        n.setRenderEffect(if (Build.VERSION.SDK_INT >= 33) lens(blur) else blur)
        canvas.drawRenderNode(n)
    }

    @RequiresApi(33)
    private fun lens(blur: RenderEffect): RenderEffect {
        val s = RuntimeShader(LENS)
        s.setFloatUniform("size", width.toFloat(), height.toFloat())
        s.setFloatUniform("band", 20 * dp)
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "content"), blur)
    }

    private companion object {
        const val LENS = """
            uniform shader content;
            uniform float2 size;
            uniform float band;
            half4 main(float2 p) {
                float2 h = size * 0.5;
                float2 q = p - h;
                float2 d = q - float2(clamp(q.x, h.y - h.x, h.x - h.y), 0.0);
                float l = length(d);
                float t = 1.0 - clamp((h.y - l) / band, 0.0, 1.0);
                float2 n = d / max(l, 0.001);
                half4 col = content.eval(p - n * t * t * band);
                col.rgb += half3(t * t * t * 0.25);
                return col;
            }
        """
    }
}
