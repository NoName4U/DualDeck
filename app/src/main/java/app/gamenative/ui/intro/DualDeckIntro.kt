package app.gamenative.ui.intro

import android.content.Context
import android.graphics.BlurMaskFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gamenative.R

/*
 * DualDeck launch intro.
 *
 * DualDeckIntro       – top screen. Owns the clock, plays the sound, calls onFinished.
 * DualDeckIntroBottom – bottom screen. Reads the same clock; safe to leave out on one-screen devices.
 *
 * Starts on the exact frame Android 12+'s splash shows (the DD logo, 1 dp per logo unit, centred
 * on #0B0D13), then the logo glides aside as DUAL and DECK rise in and a light sweeps across it.
 * 2.6 s (1.6 s of motion, then a hold and a fade). Any tap or key press skips. If the system "Remove animations" setting is on, it finishes at once.
 *
 * Artwork: res/drawable/dualdeck_intro_d.xml, dualdeck_intro_dual.xml, dualdeck_intro_deck.xml
 * (shapes only; gradients and the woven shadows are painted here). Sound: res/raw/dualdeck_intro.ogg.
 */

/** Shared clock so the second-screen composable follows the top one. */
object DualDeckIntroTimeline {
    const val DURATION_MS = 2600L

    /** Milliseconds since the intro started; DURATION_MS once finished or skipped. */
    var elapsedMs by mutableLongStateOf(0L)
        private set

    var skipRequested by mutableStateOf(false)
        private set

    val isRunning: Boolean get() = elapsedMs < DURATION_MS

    /** Call from anywhere (e.g. a button handler on the bottom screen) to skip. */
    fun requestSkip() { skipRequested = true }

    internal fun reset() { elapsedMs = 0L; skipRequested = false }
    internal fun advanceTo(ms: Long) { elapsedMs = ms.coerceIn(0L, DURATION_MS) }
}

// ---- Timeline (ms) -------------------------------------------------------------------------------
private const val MOVE_START = 100;  private const val MOVE_END = 600     // logo glides to the lockup
private const val GLOW_START = 100;  private const val GLOW_END = 700
private const val DUAL_START = 380;  private const val DUAL_END = 720
private const val DECK_START = 460;  private const val DECK_END = 800
private const val SWEEP_START = 750; private const val SWEEP_END = 1200
private const val LOAD_TEXT_START = 150; private const val LOAD_TEXT_END = 350
private const val BAR_START = 200;   private const val BAR_END = 2100
// DualDeck: hold the finished lockup, then fade the whole intro out into the app.
private const val FADE_START = 2150

private val EaseOut: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val EaseInOut: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

private fun progress(t: Long, start: Int, end: Int, easing: Easing): Float =
    easing.transform(((t - start).toFloat() / (end - start)).coerceIn(0f, 1f))

private fun mix(a: Float, b: Float, f: Float) = a + (b - a) * f

// ---- Geometry, in logo units (the D artwork's 200 × 200 viewport) --------------------------------
private const val INDIGO_DX = 36.5f            // the Indigo D is the white D moved by this much
private const val INDIGO_DY = 18f
private val WEAVE_CENTER = Offset(81.75f, 132f) // where the white D passes over the Indigo D
private const val WEAVE_RADIUS = 31f
private const val SHADOW_BLUR = 4.7f            // blur radius, logo units
private const val SHADOW_ALPHA = 0.55f
private const val LOCKUP_LEFT = 34.25f          // mark + name, edge to edge
private const val LOCKUP_RIGHT = 457.3f
private const val LOCKUP_TOP = 39f
private const val LOCKUP_BOTTOM = 161f
private const val WORD_STROKE = 1.54f           // softens the letter corners
private const val WORD_RISE = 10f

private val Background = Color(0xFF0B0D13)
private val WhiteTop = Color(0xFFFFFFFF);  private val WhiteBottom = Color(0xFFC9D2E1)
private val IndigoTop = Color(0xFF8F8EFF); private val IndigoBottom = Color(0xFF5142E2)
private val Glow = Color(0x596C63F0)

private class IntroArt(d: Path, val dual: Path, val deck: Path) {
    val white = d
    val indigo = Path().apply { fillType = PathFillType.EvenOdd; addPath(d, Offset(INDIGO_DX, INDIGO_DY)) }
    val weaveClip = Path().apply { addOval(Rect(WEAVE_CENTER, WEAVE_RADIUS)) }
    val markOutline = Path.combine(PathOperation.Union, white, indigo)
    val whiteBrush = Brush.verticalGradient(listOf(WhiteTop, WhiteBottom), startY = 40f, endY = 150f)
    val indigoBrush = Brush.verticalGradient(listOf(IndigoTop, IndigoBottom), startY = 55f, endY = 165f)
    val dualBrush = Brush.verticalGradient(listOf(WhiteTop, WhiteBottom), startY = 84f, endY = 116f)
    val deckBrush = Brush.verticalGradient(listOf(IndigoTop, IndigoBottom), startY = 84f, endY = 116f)
}

@Composable
private fun rememberVectorShape(id: Int): Path {
    val vector = ImageVector.vectorResource(id)
    return remember(vector) {
        Path().apply {
            fillType = PathFillType.EvenOdd
            fun collect(group: VectorGroup) {
                for (node in group) when (node) {
                    is VectorPath -> addPath(PathParser().addPathNodes(node.pathData).toPath())
                    is VectorGroup -> collect(node)
                }
            }
            collect(vector.root)
        }
    }
}

@Composable
private fun rememberIntroArt(): IntroArt {
    val d = rememberVectorShape(R.drawable.dualdeck_intro_d)
    val dual = rememberVectorShape(R.drawable.dualdeck_intro_dual)
    val deck = rememberVectorShape(R.drawable.dualdeck_intro_deck)
    return remember(d, dual, deck) { IntroArt(d, dual, deck) }
}

private fun createIntroPlayer(context: Context): MediaPlayer? = runCatching {
    MediaPlayer().apply {
        // USAGE_GAME plays on the media stream, so it follows media volume.
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        context.resources.openRawResourceFd(R.raw.dualdeck_intro).use {
            setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
        prepare()
    }
}.getOrNull()

/** Top screen. Show it as the first thing your launcher activity draws. */
@Composable
fun DualDeckIntro(onFinished: () -> Unit) {
    val context = LocalContext.current
    val finish by rememberUpdatedState(onFinished)
    val art = rememberIntroArt()
    val focus = remember { FocusRequester() }
    val player = remember { createIntroPlayer(context) }
    DisposableEffect(player) { onDispose { player?.release() } }

    LaunchedEffect(Unit) {
        DualDeckIntroTimeline.reset()
        runCatching { focus.requestFocus() }
        val animationsOff = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
        if (!animationsOff) {
            player?.start()
            val start = withFrameMillis { it }
            while (!DualDeckIntroTimeline.skipRequested) {
                val now = withFrameMillis { it } - start
                DualDeckIntroTimeline.advanceTo(now)
                if (now >= DualDeckIntroTimeline.DURATION_MS) break
            }
        }
        if (DualDeckIntroTimeline.skipRequested) player?.takeIf { it.isPlaying }?.pause()
        DualDeckIntroTimeline.advanceTo(DualDeckIntroTimeline.DURATION_MS)
        finish()
    }

    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - progress(DualDeckIntroTimeline.elapsedMs, FADE_START, DualDeckIntroTimeline.DURATION_MS.toInt(), EaseInOut) }
            .background(Background)
            .pointerInput(Unit) { detectTapGestures { DualDeckIntroTimeline.requestSkip() } }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) DualDeckIntroTimeline.requestSkip()
                true
            }
            .focusRequester(focus)
            .focusable()
    ) {
        val t = DualDeckIntroTimeline.elapsedMs // read here so only drawing reruns each frame

        // Start: exactly the splash icon (1 dp per logo unit, centred). End: mark + name, centred.
        val startScale = 1.dp.toPx()
        val endScale = minOf(
            0.82f * size.width / (LOCKUP_RIGHT - LOCKUP_LEFT),
            0.36f * size.height / (LOCKUP_BOTTOM - LOCKUP_TOP)
        )
        val move = progress(t, MOVE_START, MOVE_END, EaseInOut)
        val k = mix(startScale, endScale, move)
        val lockupCenterX = (LOCKUP_LEFT + LOCKUP_RIGHT) / 2f
        val originX = mix(size.width / 2f - 100f * startScale, size.width / 2f - lockupCenterX * endScale, move)
        val originY = mix(size.height / 2f - 100f * startScale, size.height / 2f - 100f * endScale, move)

        withTransform({
            translate(originX, originY)
            scale(k, k, pivot = Offset.Zero)
        }) {
            drawGlow(progress(t, GLOW_START, GLOW_END, EaseOut))
            drawWovenMark(art)
            drawSweep(art, t)
            drawWord(art.dual, art.dualBrush, progress(t, DUAL_START, DUAL_END, EaseOut))
            drawWord(art.deck, art.deckBrush, progress(t, DECK_START, DECK_END, EaseOut))
        }
    }
}

/** Bottom screen. Follows DualDeckIntroTimeline; leave it out on devices with one screen. */
@Composable
fun DualDeckIntroBottom() {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - progress(DualDeckIntroTimeline.elapsedMs, FADE_START, DualDeckIntroTimeline.DURATION_MS.toInt(), EaseInOut) }
            .background(Background)
            .pointerInput(Unit) { detectTapGestures { DualDeckIntroTimeline.requestSkip() } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.graphicsLayer {
                alpha = progress(DualDeckIntroTimeline.elapsedMs, LOAD_TEXT_START, LOAD_TEXT_END, EaseOut)
            }
        ) {
            BasicText(
                "LOADING YOUR LIBRARY",
                style = TextStyle(color = Color(0xFF8E95A8), fontSize = 13.sp, letterSpacing = 0.12.em)
            )
            Box(
                Modifier
                    .width(220.dp)
                    .height(5.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color(0xFF1F2430), cornerRadius = r)
                        val f = progress(DualDeckIntroTimeline.elapsedMs, BAR_START, BAR_END, EaseInOut)
                        if (f > 0f) drawRoundRect(
                            Brush.horizontalGradient(listOf(IndigoTop, IndigoBottom)),
                            size = Size(size.width * f, size.height),
                            cornerRadius = r
                        )
                    }
            )
        }
    }
}

// ---- Drawing, all in logo units ------------------------------------------------------------------

private fun DrawScope.drawGlow(amount: Float) {
    if (amount <= 0f) return
    val c = Offset(100f, 100f)
    drawCircle(Brush.radialGradient(listOf(Glow, Color.Transparent), c, 130f), 130f, c, alpha = amount)
}

/** White D, Indigo D in front, and the white D passing back over it at the bottom crossing. */
private fun DrawScope.drawWovenMark(art: IntroArt) {
    drawPath(art.white, art.whiteBrush)
    drawShadow(caster = art.indigo, onto = art.white)
    drawPath(art.indigo, art.indigoBrush)
    clipPath(art.weaveClip) {
        drawShadow(caster = art.white, onto = art.indigo)
        drawPath(art.white, art.whiteBrush)
    }
}

/** Soft shadow of [caster], visible only where it falls on [onto]. */
private fun DrawScope.drawShadow(caster: Path, onto: Path) {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(-60f, -60f, 260f, 260f), Paint())
        val shadow = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb((255 * SHADOW_ALPHA).toInt(), 0, 0, 0)
            maskFilter = BlurMaskFilter(SHADOW_BLUR, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.nativeCanvas.drawPath(caster.asAndroidPath(), shadow)
        canvas.drawPath(onto, Paint().apply { blendMode = BlendMode.DstIn })
        canvas.restore()
    }
}

private fun DrawScope.drawSweep(art: IntroArt, t: Long) {
    if (t <= SWEEP_START || t >= SWEEP_END) return
    val f = progress(t, SWEEP_START, SWEEP_END, EaseInOut)
    val alpha = when { f < 0.3f -> f / 0.3f; f > 0.7f -> (1f - f) / 0.3f; else -> 1f }
    val x = -60f + 280f * f
    val band = Path().apply {
        moveTo(x + 65f, 0f); lineTo(x + 115f, 0f); lineTo(x + 50f, 200f); lineTo(x, 200f); close()
    }
    clipPath(art.markOutline) {
        drawPath(
            band,
            Brush.horizontalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                startX = x, endX = x + 115f
            ),
            alpha = alpha
        )
    }
}

private fun DrawScope.drawWord(path: Path, brush: Brush, amount: Float) {
    if (amount <= 0f) return
    translate(top = WORD_RISE * (1f - amount)) {
        drawPath(path, brush, alpha = amount)
        drawPath(path, brush, alpha = amount, style = Stroke(width = WORD_STROKE, join = StrokeJoin.Round))
    }
}
