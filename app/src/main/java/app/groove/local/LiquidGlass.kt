package app.groove.local

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/**
 * 液态玻璃水滴手感(按青音液态玻璃的设计思路自行实现):
 * 按下时控件微微放大并跟随手指偏移,松手弹性回弹;拖出范围松手取消。
 * 只做变换动画,不拦截原有点击/长按逻辑。
 */
object LiquidGlass {

    fun dropletPress(v: View, maxScale: Float = 1.12f) {
        var animator: ValueAnimator? = null
        var downX = 0f; var downY = 0f
        fun animateTo(scale: Float, tx: Float, ty: Float, spring: Boolean) {
            animator?.cancel()
            val startScale = v.scaleX
            val startTx = v.translationX
            val startTy = v.translationY
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (spring) 380 else 160
                interpolator = if (spring) OvershootInterpolator(2.2f)
                               else android.view.animation.DecelerateInterpolator()
                addUpdateListener { a ->
                    val f = a.animatedValue as Float
                    val s = startScale + (scale - startScale) * f
                    v.scaleX = s; v.scaleY = s
                    v.translationX = startTx + (tx - startTx) * f
                    v.translationY = startTy + (ty - startTy) * f
                }
                start()
            }
        }
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    animateTo(maxScale, 0f, 0f, spring = false)
                }
                MotionEvent.ACTION_MOVE -> {
                    // 玻璃跟着手指轻微偏移,像水滴被拖动
                    val dx = ((e.rawX - downX) * 0.18f).coerceIn(-14f, 14f)
                    val dy = ((e.rawY - downY) * 0.18f).coerceIn(-10f, 10f)
                    view.translationX = dx; view.translationY = dy
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animateTo(1f, 0f, 0f, spring = true)
                }
            }
            false // 不消费事件,原点击/长按照常触发
        }
    }
}
