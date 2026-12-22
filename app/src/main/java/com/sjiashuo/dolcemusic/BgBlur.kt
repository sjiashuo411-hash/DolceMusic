package com.sjiashuo.dolcemusic

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/**
 * 背景图模糊:把封面/背景图缩小后做盒式模糊,再压暗一档,
 * 歌词在上面依然清晰;同时从图片里提取一个鲜艳的主色,
 * 用来突出当前唱到的歌词行。全部在后台线程调用,结果可缓存。
 */
object BgBlur {

    class Result(val bitmap: Bitmap, val accent: Int)

    fun process(src: Bitmap): Result {
        val small = downscale(src, 112)
        val accent = accentColor(small)
        val blurred = boxBlur(small, radius = 7, passes = 2)
        darken(blurred, 0.72f)
        return Result(blurred, accent)
    }

    private fun downscale(src: Bitmap, maxSide: Int): Bitmap {
        val side = max(src.width, src.height)
        if (side <= maxSide) return src.copy(Bitmap.Config.ARGB_8888, true)
        val k = maxSide.toFloat() / side
        return Bitmap.createScaledBitmap(
            src, max(1, (src.width * k).toInt()), max(1, (src.height * k).toInt()), true
        ).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** 两遍盒式模糊(横+竖),小图上计算,速度快且效果接近高斯模糊 */
    private fun boxBlur(src: Bitmap, radius: Int, passes: Int): Bitmap {
        val w = src.width; val h = src.height
        var pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(passes) {
            blurPass(pixels, tmp, w, h, radius, horizontal = true)
            blurPass(tmp, pixels, w, h, radius, horizontal = false)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun blurPass(input: IntArray, output: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val window = radius * 2 + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0; var g = 0; var b = 0
                for (d in -radius..radius) {
                    val px = if (horizontal) input[y * w + (x + d).coerceIn(0, w - 1)]
                             else input[(y + d).coerceIn(0, h - 1) * w + x]
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px)
                }
                output[y * w + x] = Color.rgb(r / window, g / window, b / window)
            }
        }
    }

    private fun darken(bmp: Bitmap, factor: Float) {
        val w = bmp.width; val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = Color.rgb(
                (Color.red(p) * factor).toInt(),
                (Color.green(p) * factor).toInt(),
                (Color.blue(p) * factor).toInt()
            )
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    /**
     * 提取主色:优先取饱和度高、明暗适中的像素加权平均(封面里最鲜艳的颜色),
     * 再把亮度提到足够高,保证歌词在压暗的模糊背景上突出又不刺眼。
     * 图片接近灰度时退回白色。
     */
    private fun accentColor(bmp: Bitmap): Int {
        var rSum = 0.0; var gSum = 0.0; var bSum = 0.0; var wSum = 0.0
        val hsv = FloatArray(3)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                Color.colorToHSV(p, hsv)
                val sat = hsv[1]; val value = hsv[2]
                if (sat > 0.35f && value in 0.2f..0.95f) {
                    val weight = sat * sat
                    rSum += Color.red(p) * weight
                    gSum += Color.green(p) * weight
                    bSum += Color.blue(p) * weight
                    wSum += weight
                }
                x += 2
            }
            y += 2
        }
        if (wSum == 0.0) return Color.WHITE
        val base = Color.rgb(
            (rSum / wSum).toInt().coerceIn(0, 255),
            (gSum / wSum).toInt().coerceIn(0, 255),
            (bSum / wSum).toInt().coerceIn(0, 255)
        )
        Color.colorToHSV(base, hsv)
        hsv[1] = min(hsv[1], 0.75f)
        hsv[2] = max(hsv[2], 0.85f)
        return Color.HSVToColor(hsv)
    }
}
