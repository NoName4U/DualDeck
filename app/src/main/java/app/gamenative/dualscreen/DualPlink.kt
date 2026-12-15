package app.gamenative.dualscreen

import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * DualDeck's soft "bloop" for a gem landing: made here, not recorded. A sine that slides up an
 * octave in its first 65 ms, then fades fast, written once as a WAV for SoundPool.
 */
internal object DualPlink {
    private const val RATE = 44100
    private const val SECONDS = 0.16
    private const val FROM_HZ = 620.0
    private const val TO_HZ = 1240.0
    private const val SLIDE = 0.065

    fun file(context: Context): File {
        val out = File(context.cacheDir, "dualdeck_bloop_v1.wav")
        if (!out.exists() || out.length() == 0L) out.writeBytes(wav(samples()))
        return out
    }

    internal fun samples(): ShortArray {
        val n = (RATE * SECONDS).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val hz = if (t < SLIDE) FROM_HZ * Math.pow(TO_HZ / FROM_HZ, t / SLIDE) else TO_HZ
            phase += 2 * PI * hz / RATE
            val attack = (t / 0.004).coerceAtMost(1.0) // no click at the start
            val v = (sin(phase) + 0.15 * sin(2 * phase)) * attack * exp(-t * 28) * 0.5
            (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    internal fun wav(samples: ShortArray): ByteArray {
        val data = samples.size * 2
        return ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data)
            samples.forEach { putShort(it) }
        }.array()
    }
}
