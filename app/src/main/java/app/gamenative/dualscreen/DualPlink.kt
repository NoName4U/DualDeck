package app.gamenative.dualscreen

import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * DualDeck's "plink" for a gem landing: made here, not recorded. A short bell-like tone (a sine
 * with a quieter octave and fifth above) with a quick fade, written once as a WAV for SoundPool,
 * which plays it at different speeds for different notes.
 */
internal object DualPlink {
    private const val RATE = 44100
    private const val SECONDS = 0.22
    private const val BASE_HZ = 880.0

    fun file(context: Context): File {
        val out = File(context.cacheDir, "dualdeck_plink_v1.wav")
        if (!out.exists() || out.length() == 0L) out.writeBytes(wav(samples()))
        return out
    }

    internal fun samples(): ShortArray {
        val n = (RATE * SECONDS).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val attack = (t / 0.004).coerceAtMost(1.0) // no click at the start
            val tone = sin(2 * PI * BASE_HZ * t) +
                0.35 * sin(2 * PI * BASE_HZ * 2 * t) * exp(-t * 30) +
                0.2 * sin(2 * PI * BASE_HZ * 3 * t) * exp(-t * 45)
            val v = tone * attack * exp(-t * 18) * 0.5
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
