package com.sjiashuo.dolcemusic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.media3.common.C
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 音频可视化数据:直接从播放器解码出的 PCM 里算频谱和波形,
 * 不用系统 Visualizer 接口,所以不需要麦克风权限,也不会录到环境声音。
 * 样式参考 gauravk95/audio-visualizer-android(Apache-2.0)的
 * Blob/Blast/Wave/Bar/CircleLine/Hifi,
 * 这里是自己实现的绘制和 FFT,没有引入那个库。
 */
object VisualizerTap {
    /** 高级设置里打开音频可视化后才分析,关着时零开销 */
    @Volatile var enabled = false

    /** 64 个频段的强度 0..1(低频到高频),音频线程写入,界面线程读取 */
    @Volatile var bands: FloatArray = FloatArray(64)

    /** 128 个波形采样 -1..1 */
    @Volatile var waveform: FloatArray = FloatArray(128)

    @Volatile var updatedAt = 0L
}

/** 挂在 ExoPlayer 音频链上的旁路分析器:声音原样播放,只顺手分析一份 PCM */
class VisualizerAnalyzer : TeeAudioProcessor.AudioBufferSink {
    private var sampleRate = 44100
    private var channelCount = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private val ring = FloatArray(FFT_SIZE)
    private var ringPos = 0
    private var sinceFft = 0
    private val window = FloatArray(FFT_SIZE) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (FFT_SIZE - 1))).toFloat()
    }
    private val re = FloatArray(FFT_SIZE)
    private val im = FloatArray(FFT_SIZE)

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        this.sampleRate = sampleRateHz
        this.channelCount = channelCount
        this.encoding = encoding
        ring.fill(0f); ringPos = 0; sinceFft = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!VisualizerTap.enabled) return
        try { analyze(buffer.duplicate()) } catch (e: Exception) { /* 分析失败绝不能影响播放 */ }
    }

    private fun analyze(buf: ByteBuffer) {
        val channels = max(1, channelCount)
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frameBytes = channels * 2
                while (buf.remaining() >= frameBytes) {
                    val sample = buf.short / 32768f
                    buf.position(buf.position() + frameBytes - 2)
                    push(sample)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frameBytes = channels * 4
                while (buf.remaining() >= frameBytes) {
                    val sample = buf.float.coerceIn(-1f, 1f)
                    buf.position(buf.position() + frameBytes - 4)
                    push(sample)
                }
            }
            else -> return
        }
    }

    private fun push(sample: Float) {
        ring[ringPos] = sample
        ringPos = (ringPos + 1) % FFT_SIZE
        if (++sinceFft >= 512) {
            sinceFft = 0
            compute()
        }
    }

    private fun compute() {
        // 波形:取最近的采样降到 128 个点
        val wave = FloatArray(128)
        for (i in 0 until 128) {
            var peak = 0f
            for (j in 0 until 8) {
                val s = ring[(ringPos + FFT_SIZE - 1024 + i * 8 + j) % FFT_SIZE]
                if (abs(s) > abs(peak)) peak = s
            }
            wave[i] = peak
        }
        // FFT
        for (i in 0 until FFT_SIZE) {
            re[i] = ring[(ringPos + i) % FFT_SIZE] * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val sr = sampleRate.toFloat()
        val bands = FloatArray(64)
        val minFreq = 40.0
        val maxFreq = min(16000.0, sr / 2.0)
        for (b in 0 until 64) {
            val f0 = minFreq * Math.pow(maxFreq / minFreq, b / 64.0)
            val f1 = minFreq * Math.pow(maxFreq / minFreq, (b + 1) / 64.0)
            val k0 = max(1, (f0 * FFT_SIZE / sr).toInt())
            val k1 = max(k0 + 1, (f1 * FFT_SIZE / sr).toInt())
            var mag = 0f
            for (k in k0 until min(k1, FFT_SIZE / 2)) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                if (m > mag) mag = m
            }
            val db = 20.0 * log10(mag / FFT_SIZE + 1e-9)
            bands[b] = ((db + 72.0) / 58.0).toFloat().coerceIn(0f, 1f)
        }
        VisualizerTap.waveform = wave
        VisualizerTap.bands = bands
        VisualizerTap.updatedAt = System.currentTimeMillis()
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cwr = 1f; var cwi = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cwr - im[i + k + len / 2] * cwi
                    val vi = re[i + k + len / 2] * cwi + im[i + k + len / 2] * cwr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nwr = cwr * wr - cwi * wi
                    cwi = cwr * wi + cwi * wr
                    cwr = nwr
                }
                i += len
            }
            len = len shl 1
        }
    }

    companion object { private const val FFT_SIZE = 2048 }
}

/**
 * 可视化绘制:六种样式,参考 gauravk95/audio-visualizer-android(Apache-2.0):
 * Blob 泡泡 / Blast 爆发 / Wave 波浪 / Bar 条形 / CircleLine 圆线 / Hifi 圆环波浪。
 * 数据来自 VisualizerTap,暂停或没数据时慢慢落回平线。
 */
class AudioVisualizerView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var style: Int = 0
        set(value) { field = value.coerceIn(0, 5); invalidate() }

    var barColor: Int = Color.WHITE
        set(value) { field = value; gradient = null; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val shown = FloatArray(64)
    private val peaks = FloatArray(64)
    private val shownWave = FloatArray(128)
    private var gradient: LinearGradient? = null
    private var gradientHeight = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val fresh = System.currentTimeMillis() - VisualizerTap.updatedAt < 300
        val bands = VisualizerTap.bands
        val wave = VisualizerTap.waveform
        var active = false
        for (i in 0 until 64) {
            val target = if (fresh) bands[i] else 0f
            shown[i] += (target - shown[i]) * if (target > shown[i]) 0.55f else 0.14f
            if (shown[i] > peaks[i]) peaks[i] = shown[i] else peaks[i] = max(0f, peaks[i] - 0.006f)
            if (shown[i] > 0.002f) active = true
        }
        for (i in 0 until 128) {
            val target = if (fresh) wave[i] else 0f
            shownWave[i] += (target - shownWave[i]) * 0.6f
            if (abs(shownWave[i]) > 0.002f) active = true
        }
        if (width == 0 || height == 0) return
        when (style) {
            1 -> drawBlast(canvas)
            2 -> drawWave(canvas)
            3 -> drawBar(canvas)
            4 -> drawCircleLine(canvas)
            5 -> drawHifi(canvas)
            else -> drawBlob(canvas)
        }
        // 播放中 60fps 刷新;暂停落回平线后也不能完全停下,否则恢复播放时没人叫醒它,
        // 要等歌词换行触发重绘才动。可见时保持低频轮询,数据一恢复立刻跟上
        if (active || fresh) postInvalidateDelayed(16) else postInvalidateDelayed(200)
    }

    private fun bandAt(fraction: Float): Float {
        val pos = fraction.coerceIn(0f, 1f) * 63f
        val i = pos.toInt().coerceIn(0, 62)
        val frac = pos - i
        return shown[i] * (1f - frac) + shown[i + 1] * frac
    }

    private fun peakAt(fraction: Float): Float {
        val pos = fraction.coerceIn(0f, 1f) * 63f
        val i = pos.toInt().coerceIn(0, 62)
        val frac = pos - i
        return peaks[i] * (1f - frac) + peaks[i + 1] * frac
    }

    /** 低频节拍强度 0..1 */
    private fun beat(): Float {
        var sum = 0f
        for (i in 0 until 6) sum += shown[i]
        return (sum / 6f).coerceIn(0f, 1f)
    }

    private fun verticalGradient(): LinearGradient {
        if (gradient == null || gradientHeight != height) {
            gradientHeight = height
            gradient = LinearGradient(
                0f, height.toFloat(), 0f, 0f,
                intArrayOf(barColor, lighten(barColor), Color.WHITE),
                floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
            )
        }
        return gradient!!
    }

    private fun lighten(color: Int): Int {
        fun ch(shift: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v + (255 - v) * 0.45f).toInt().coerceIn(0, 255)
        }
        return Color.argb(255, ch(16), ch(8), ch(0))
    }

    /** 样条平滑路径(Catmull-Rom 转贝塞尔) */
    private fun splinePath(xs: FloatArray, ys: FloatArray, close: Boolean = false): Path {
        path.reset()
        val n = xs.size
        if (n < 2) return path
        path.moveTo(xs[0], ys[0])
        for (i in 0 until n - 1) {
            val p0 = if (close) (i - 1 + n) % n else max(0, i - 1)
            val p3 = if (close) (i + 2) % n else min(n - 1, i + 2)
            val c1x = xs[i] + (xs[i + 1] - xs[p0]) / 6f
            val c1y = ys[i] + (ys[i + 1] - ys[p0]) / 6f
            val c2x = xs[i + 1] - (xs[p3] - xs[i]) / 6f
            val c2y = ys[i + 1] - (ys[p3] - ys[i]) / 6f
            path.cubicTo(c1x, c1y, c2x, c2y, xs[i + 1], ys[i + 1])
        }
        if (close) path.close()
        return path
    }

    /** Blob:中心一团泡泡,半径随频谱平滑起伏,适合慢歌 */
    private fun drawBlob(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) * (0.26f + beat() * 0.05f)
        val count = 48
        val xs = FloatArray(count + 1)
        val ys = FloatArray(count + 1)
        for (i in 0..count) {
            val idx = i % count
            val angle = 2.0 * PI * idx / count - PI / 2
            // 相邻频段平均,让泡泡边缘圆润不扎手
            val v = (bandAt(idx / (count - 1f)) +
                bandAt(((idx + 1) % count) / (count - 1f))) / 2f
            val r = base + v * min(width, height) * 0.20f
            xs[i] = cx + (cos(angle) * r).toFloat()
            ys[i] = cy + (sin(angle) * r).toFloat()
        }
        paint.style = Paint.Style.FILL
        paint.shader = verticalGradient()
        paint.alpha = 150
        canvas.drawPath(splinePath(xs, ys, close = true), paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.color = lighten(barColor)
        paint.alpha = 240
        canvas.drawPath(splinePath(xs, ys, close = true), paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.alpha = 200
        canvas.drawCircle(cx, cy, dp(3f) + beat() * dp(4f), paint)
    }

    /** Blast:从中心向外随机爆发的射线,随节拍炸开,适合快歌 */
    private fun drawBlast(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val maxR = min(width, height) * 0.48f
        val count = 90
        // 每 90ms 换一批随机数,爆发感强又不至于每帧乱闪
        val tick = System.currentTimeMillis() / 90L
        paint.style = Paint.Style.STROKE
        paint.color = barColor
        for (i in 0 until count) {
            val rnd = pseudoRandom(i * 131L + tick * 17L)
            val rnd2 = pseudoRandom(i * 57L + tick * 29L + 7L)
            val angle = 2.0 * PI * i / count + (rnd - 0.5) * 0.12
            val v = bandAt(i / (count - 1f))
            val inner = maxR * 0.12f * rnd2
            val outer = inner + (0.15f + v * 0.85f) * maxR * (0.45f + rnd * 0.55f)
            paint.strokeWidth = dp(1.5f) + v * dp(3f)
            paint.alpha = (90 + v * 165).toInt().coerceIn(0, 255)
            canvas.drawLine(
                cx + (cos(angle) * inner).toFloat(), cy + (sin(angle) * inner).toFloat(),
                cx + (cos(angle) * outer).toFloat(), cy + (sin(angle) * outer).toFloat(), paint
            )
            if (rnd > 0.82f) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(
                    cx + (cos(angle) * outer).toFloat(), cy + (sin(angle) * outer).toFloat(),
                    dp(2f) + v * dp(3f), paint
                )
                paint.style = Paint.Style.STROKE
            }
        }
        paint.style = Paint.Style.FILL
        paint.color = lighten(barColor)
        paint.alpha = 220
        canvas.drawCircle(cx, cy, dp(4f) + beat() * dp(10f), paint)
    }

    private fun pseudoRandom(seed: Long): Float {
        var x = seed * -7046029254386353131L
        x = x xor (x ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 29)
        return ((x ushr 11) and 0xFFFFF).toFloat() / 0xFFFFF.toFloat()
    }

    /** Wave:底部填充的波浪,频谱样条曲线 */
    private fun drawWave(canvas: Canvas) {
        val count = 48
        val xs = FloatArray(count) { width * it / (count - 1f) }
        val ys = FloatArray(count) { height - max(dp(2f), bandAt(it / (count - 1f)) * height * 0.92f) }
        paint.style = Paint.Style.FILL
        paint.shader = verticalGradient()
        paint.alpha = 130
        val fill = Path(splinePath(xs, ys))
        fill.lineTo(width.toFloat(), height.toFloat())
        fill.lineTo(0f, height.toFloat())
        fill.close()
        canvas.drawPath(fill, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.alpha = 245
        canvas.drawPath(splinePath(xs, ys), paint)
        paint.shader = null
    }

    /** Bar:经典底部条形频谱 */
    private fun drawBar(canvas: Canvas) {
        val count = 40
        val slot = width.toFloat() / count
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = slot * 0.52f
        paint.shader = verticalGradient()
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val x = slot * i + slot / 2f
            val h = max(dp(3f), v * height * 0.92f)
            paint.alpha = 235
            canvas.drawLine(x, height.toFloat(), x, height - h, paint)
            val peak = peakAt(i / (count - 1f))
            if (peak > 0.02f) {
                paint.alpha = 150
                val py = height - peak * height * 0.92f - dp(5f)
                canvas.drawLine(x - slot * 0.26f, py, x + slot * 0.26f, py, paint)
            }
        }
        paint.shader = null
    }

    /** CircleLine:圆形条形频谱 */
    private fun drawCircleLine(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) * (0.27f + beat() * 0.03f)
        val count = 72
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(dp(2f), (2.0 * PI * base / count * 0.5).toFloat())
        paint.color = barColor
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val angle = 2.0 * PI * i / count - PI / 2
            val r1 = base + max(dp(3f), v * min(width, height) * 0.32f)
            paint.alpha = 235
            canvas.drawLine(
                cx + (cos(angle) * base).toFloat(), cy + (sin(angle) * base).toFloat(),
                cx + (cos(angle) * r1).toFloat(), cy + (sin(angle) * r1).toFloat(), paint
            )
        }
        paint.strokeWidth = dp(1.5f)
        paint.color = Color.WHITE
        paint.alpha = 70
        canvas.drawCircle(cx, cy, base - dp(6f), paint)
    }

    /** Hifi:圆形波浪环,填充加描边 */
    private fun drawHifi(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) * (0.30f + beat() * 0.03f)
        val count = 64
        val xs = FloatArray(count + 1)
        val ys = FloatArray(count + 1)
        for (i in 0..count) {
            val idx = i % count
            val angle = 2.0 * PI * idx / count - PI / 2
            val r = base + bandAt(idx / (count - 1f)) * min(width, height) * 0.26f
            xs[i] = cx + (cos(angle) * r).toFloat()
            ys[i] = cy + (sin(angle) * r).toFloat()
        }
        paint.style = Paint.Style.FILL
        paint.color = barColor
        paint.alpha = 70
        canvas.drawPath(splinePath(xs, ys, close = true), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.color = lighten(barColor)
        paint.alpha = 240
        canvas.drawPath(splinePath(xs, ys, close = true), paint)
        paint.strokeWidth = dp(1.5f)
        paint.color = Color.WHITE
        paint.alpha = 60
        canvas.drawCircle(cx, cy, base - dp(8f), paint)
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
