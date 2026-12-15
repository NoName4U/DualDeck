package app.gamenative.dualscreen

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPlinkTest {
    @Test
    fun theWavIsAShortMonoClipThatFadesOut() {
        val samples = DualPlink.samples()
        val wav = DualPlink.wav(samples)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals(44 + samples.size * 2, wav.size)
        // Starts silent (no click), ends near silent.
        assertEquals(0, samples.first().toInt())
        assertTrue(samples.takeLast(200).all { kotlin.math.abs(it.toInt()) < 400 })
    }

    @Test
    fun gemsLandOneAtATimeAndKeepLanding() {
        val layout = SceneLayout(400.dp, 420.dp)
        val landings = (0..200).mapNotNull { layout.latestLanding(it * 0.05f)?.time }.distinct()
        // Ten seconds of scene: several gems have landed, each later than the last.
        assertTrue(landings.size >= 5)
        assertEquals(landings.sorted(), landings)
    }

    @Test
    fun gemsLandInBurstsOnTheBeat() {
        val layout = SceneLayout(400.dp, 420.dp)
        val landings = (0..3000).mapNotNull { layout.latestLanding(it * 0.01f)?.time }.distinct()
        assertTrue(landings.size >= 30)
        val gaps = landings.zipWithNext { a, b -> (b - a) / BEAT_SECONDS }
        // Every gap is a whole number of beats: inside a burst one, between bursts more.
        gaps.forEach { assertEquals(Math.round(it).toFloat(), it, 0.01f) }
        assertTrue(gaps.any { Math.round(it) == 1 })
        // The pauses vary, so it doesn't feel like a metronome.
        assertTrue(gaps.filter { Math.round(it) > 1 }.map { Math.round(it) }.distinct().size >= 3)
    }
}
