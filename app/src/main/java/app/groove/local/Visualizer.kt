package app.groove.local

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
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
 * 样式参考 GautamChibde/android-audio-visualizer(Apache-2.0)的六种可视化,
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

/** 挂在 ExoPlayer 音频链上的透传处理器:声音原样通过,只顺手分析一份 */
class VisualizerProcessor : AudioProcessor {
    private var format: AudioFormat? = null
    private var output: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    private val ring = FloatArray(FFT_SIZE)
    private var ringPos = 0
    private var sinceFft = 0
    private val window = FloatArray(FFT_SIZE) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (FFT_SIZE - 1))).toFloat()
    }
    private val re = FloatArray(FFT_SIZE)
    private val im = FloatArray(FFT_SIZE)

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        format = inputAudioFormat
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        if (VisualizerTap.enabled) {
            try { analyze(inputBuffer.duplicate()) } catch (e: Exception) { /* 分析失败绝不能影响播放 */ }
        }
        val out = ByteBuffer.allocateDirect(inputBuffer.remaining()).order(inputBuffer.order())
        out.put(inputBuffer)
        out.flip()
        output = out
    }

    override fun queueEndOfStream() { inputEnded = true }

    override fun getOutput(): ByteBuffer {
        val out = output
        output = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && output === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        output = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        ring.fill(0f); ringPos = 0; sinceFft = 0
    }

    override fun reset() {
        flush()
        format = null
    }

    private fun analyze(buf: ByteBuffer) {
        val f = format ?: return
        val channels = max(1, f.channelCount)
        when (f.encoding) {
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
        val sampleRate = (format?.sampleRate ?: 44100).toFloat()
        val bands = FloatArray(64)
        val minFreq = 40.0
        val maxFreq = min(16000.0, sampleRate / 2.0)
        for (b in 0 until 64) {
            val f0 = minFreq * Math.pow(maxFreq / minFreq, b / 64.0)
            val f1 = minFreq * Math.pow(maxFreq / minFreq, (b + 1) / 64.0)
            val k0 = max(1, (f0 * FFT_SIZE / sampleRate).toInt())
            val k1 = max(k0 + 1, (f1 * FFT_SIZE / sampleRate).toInt())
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
 * 可视化绘制:六种样式(条形/线形/圆形/圆条/线条/方条),
 * 顶部样式按钮切换。数据来自 VisualizerTap,暂停或没数据时慢慢落回平线。
 */
class AudioVisualizerView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var style: Int = 0
        set(value) { field = value.coerceIn(0, 5); invalidate() }

    var barColor: Int = Color.WHITE
        set(value) { field = value; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val shown = FloatArray(64)
    private val peaks = FloatArray(64)
    private val shownWave = FloatArray(128)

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
            1 -> drawLine(canvas)
            2 -> drawCircle(canvas)
            3 -> drawCircleBar(canvas)
            4 -> drawLineBar(canvas)
            5 -> drawSquareBar(canvas)
            else -> drawBar(canvas)
        }
        if (active || fresh) postInvalidateDelayed(16)
    }

    private fun bandAt(fraction: Float): Float {
        val pos = fraction.coerceIn(0f, 1f) * 63f
        val i = pos.toInt().coerceIn(0, 62)
        val frac = pos - i
        return shown[i] * (1f - frac) + shown[i + 1] * frac
    }

    private fun drawBar(canvas: Canvas) {
        val count = 40
        val slot = width.toFloat() / count
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = slot * 0.52f
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val x = slot * i + slot / 2f
            val h = max(dp(3f), v * height * 0.92f)
            paint.color = barColor
            paint.alpha = 235
            canvas.drawLine(x, height.toFloat(), x, height - h, paint)
            val peak = bandPeakAt(i / (count - 1f))
            if (peak > 0.02f) {
                paint.alpha = 160
                val py = height - peak * height * 0.92f - dp(5f)
                canvas.drawLine(x - slot * 0.26f, py, x + slot * 0.26f, py, paint)
            }
        }
    }

    private fun bandPeakAt(fraction: Float): Float {
        val pos = fraction.coerceIn(0f, 1f) * 63f
        val i = pos.toInt().coerceIn(0, 62)
        val frac = pos - i
        return peaks[i] * (1f - frac) + peaks[i + 1] * frac
    }

    private fun drawLine(canvas: Canvas) {
        val mid = height / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.color = barColor
        paint.alpha = 90
        path.reset()
        for (i in 0 until 128) {
            val x = width * i / 127f
            val y = mid + shownWave[i] * height * 0.42f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
        paint.alpha = 240
        path.reset()
        for (i in 0 until 128) {
            val x = width * i / 127f
            val y = mid - shownWave[i] * height * 0.42f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawCircle(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) * 0.30f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = Color.WHITE
        paint.alpha = 70
        canvas.drawCircle(cx, cy, base, paint)
        paint.strokeWidth = dp(2.5f)
        paint.color = barColor
        paint.alpha = 240
        path.reset()
        for (i in 0..128) {
            val angle = 2.0 * PI * i / 128.0 - PI / 2
            val r = base + shownWave[i % 128] * base * 0.85f
            val x = cx + (cos(angle) * r).toFloat()
            val y = cy + (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawCircleBar(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) * 0.28f
        val count = 72
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(dp(2f), (2.0 * PI * base / count * 0.5).toFloat())
        paint.color = barColor
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val angle = 2.0 * PI * i / count - PI / 2
            val r0 = base
            val r1 = base + max(dp(3f), v * min(width, height) * 0.30f)
            paint.alpha = 235
            canvas.drawLine(
                cx + (cos(angle) * r0).toFloat(), cy + (sin(angle) * r0).toFloat(),
                cx + (cos(angle) * r1).toFloat(), cy + (sin(angle) * r1).toFloat(), paint
            )
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = Color.WHITE
        paint.alpha = 70
        canvas.drawCircle(cx, cy, base - dp(6f), paint)
    }

    private fun drawLineBar(canvas: Canvas) {
        val count = 40
        val slot = width.toFloat() / count
        val mid = height / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = slot * 0.52f
        paint.color = barColor
        paint.alpha = 235
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val x = slot * i + slot / 2f
            val h = max(dp(3f), v * height * 0.46f)
            canvas.drawLine(x, mid - h, x, mid + h, paint)
        }
        paint.strokeWidth = dp(1.5f)
        paint.color = Color.WHITE
        paint.alpha = 80
        canvas.drawLine(0f, mid, width.toFloat(), mid, paint)
    }

    private fun drawSquareBar(canvas: Canvas) {
        val count = 24
        val slot = width.toFloat() / count
        val seg = slot * 0.62f
        val gap = dp(3f)
        val maxSegs = max(4, (height / (seg + gap)).toInt())
        paint.style = Paint.Style.FILL
        paint.color = barColor
        for (i in 0 until count) {
            val v = bandAt(i / (count - 1f))
            val lit = max(1, (v * maxSegs).toInt())
            val x = slot * i + (slot - seg) / 2f
            for (s in 0 until maxSegs) {
                val y = height - (s + 1) * (seg + gap)
                paint.alpha = if (s < lit) 235 else 36
                canvas.drawRect(x, y, x + seg, y + seg, paint)
            }
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
