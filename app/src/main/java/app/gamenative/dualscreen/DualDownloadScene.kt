package app.gamenative.dualscreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.gamenative.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** The gems' colors: candy-bright, each with a light and a dark shade for the gloss. */
private val GemColors = listOf(
    Color(0xFF6BD66B), // green
    Color(0xFF5AB8F5), // blue
    Color(0xFFF56A8C), // pink
    Color(0xFFB07CF2), // purple
    Color(0xFFFFC94D), // yellow
)

/**
 * DualDeck's download scene: glossy gems ride hooks along a wire, drop off one by one over the
 * game's tile and land in it, and the tile fills with purple from the bottom as the download goes.
 * [progress] is 0..1, or null when the size isn't known yet; [running] false holds everything still
 * (paused). [art] draws what is inside the tile: the game's icon, or DualDeck's logo for an update.
 */
@Composable
internal fun DualDownloadScene(
    progress: Float?,
    running: Boolean,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    art: @Composable () -> Unit,
) {
    val palette = LocalDualPalette.current
    val time = rememberSceneClock(running)
    BoxWithConstraints(modifier.fillMaxSize().dualStripes(palette)) {
        val layout = SceneLayout(maxWidth, maxHeight)
        val t = time.floatValue
        val landing = layout.latestLanding(t)
        val pulse = landing?.let { exp(-(t - it.time) * 9f) } ?: 0f
        // Each gem bloops softly as it lands.
        LaunchedEffect(landing?.time) {
            if (landing != null && running && t - landing.time < 0.2f) DualSounds.drop()
        }

        // Wire, hooks and gems. Falling gems pass behind the tile, so they look like they drop in.
        Canvas(Modifier.fillMaxSize()) { drawWire(layout, t, palette, running) }

        Column(
            Modifier.fillMaxWidth().offset(y = layout.tileTop),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FillingTile(layout.tile, progress ?: 0f, t, pulse, art)
            Spacer(Modifier.height(layout.tile * 0.16f))
            Text(
                title,
                color = palette.text,
                fontSize = (layout.tile.value * 0.16f).coerceIn(15f, 30f).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            ProgressBar(progress, Modifier.width(layout.tile * 2.2f).height(10.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                detail,
                color = palette.muted,
                fontSize = (layout.tile.value * 0.1f).coerceIn(12f, 18f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
        if (footer != null) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 10.dp)) { footer() }
        }
        DropSoundButton(Modifier.align(Alignment.BottomEnd).padding(10.dp))
    }
}

/** Mutes or unmutes just the gems' bloops. Hidden while all of DualDeck's sounds are off. */
@Composable
private fun DropSoundButton(modifier: Modifier) {
    val palette = LocalDualPalette.current
    val context = LocalContext.current
    val soundsOn by DualSounds.enabled.collectAsState()
    val dropsOn by DualSounds.dropsEnabled.collectAsState()
    if (!soundsOn) return
    Box(
        modifier
            .size(36.dp)
            .chiclet(palette, CircleShape)
            .clickable { DualSounds.setDropsEnabled(context, !dropsOn) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (dropsOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
            contentDescription = stringResource(
                if (dropsOn) R.string.dualdeck_drop_sounds_mute else R.string.dualdeck_drop_sounds_unmute,
            ),
            tint = if (dropsOn) palette.text else palette.muted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Seconds since the scene started, frozen while not [running]. */
@Composable
private fun rememberSceneClock(running: Boolean): androidx.compose.runtime.MutableFloatState {
    val time = remember { mutableFloatStateOf(0f) }
    val isRunning by rememberUpdatedState(running)
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                if (isRunning) time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    return time
}

/**
 * Where everything sits, and the motion as a function of time alone: hook i is at
 * x = (t·speed + i·spacing) mod loop − spacing. Each pass of a hook over the middle is one cycle;
 * on most cycles it carries a gem, which lets go over the tile and falls into it.
 */
internal class SceneLayout(val width: Dp, val height: Dp) {
    val tile: Dp = min(height * 0.42f, width * 0.3f)
    val tileTop: Dp = height * 0.25f
    val wireY: Dp = height * 0.1f
    val gem: Dp = tile * 0.2f
    private val spacing = tile * 0.3f
    private val hooks = maxOf(4, ((width + spacing * 2) / spacing).toInt() + 1)
    private val loop = spacing * hooks
    private val speed = spacing / BEAT_SECONDS // one hook over the middle per beat
    private val gravity = tile * 9f // per second²

    /** How long a gem falls from its hook to inside the tile. */
    val fallSeconds: Float = sqrt(2f * ((tileTop + tile * 0.3f) - (wireY + gem)).value / gravity.value)

    /** Gems on hooks, and falling ones, at time [t]. */
    fun gems(t: Float): List<SceneGem> {
        val out = ArrayList<SceneGem>(hooks + 2)
        val center = width / 2
        for (i in 0 until hooks) {
            val phase = t * speed.value + i * spacing.value
            val cycle = floor(phase / loop.value).toInt()
            val x = phase - cycle * loop.value - spacing.value
            val sway = sin(t * 2.6f + i) * 7f
            if (x < center.value) {
                if (hasGem(i, cycle)) out += SceneGem(x, (wireY + gem * 0.75f).value, colorOf(i, cycle), sway, true, x)
            } else if (hasGem(i, cycle)) {
                // Let go over the middle at tc; falling for [fallSeconds] after.
                val age = (x - center.value) / speed.value
                if (age < fallSeconds) {
                    val y = (wireY + gem * 0.75f).value + 0.5f * gravity.value * age * age
                    out += SceneGem(center.value, y, colorOf(i, cycle), sway + age * 260f, false, x)
                }
            }
        }
        return out
    }

    /** Hooks along the wire at time [t]: their x positions. */
    fun hookXs(t: Float): List<Float> = (0 until hooks).map { i ->
        val phase = t * speed.value + i * spacing.value
        phase - floor(phase / loop.value) * loop.value - spacing.value
    }

    /** The last gem to land in the tile by time [t], if any: when, and its note. */
    fun latestLanding(t: Float): SceneLanding? {
        var latest: SceneLanding? = null
        val center = width / 2
        for (i in 0 until hooks) {
            val phase = t * speed.value + i * spacing.value
            for (back in 0..1) {
                val cycle = floor(phase / loop.value).toInt() - back
                // The time this cycle's gem passed the middle, and landed.
                val crossed = ((cycle * loop.value + center.value + spacing.value) - i * spacing.value) / speed.value
                val landed = crossed + fallSeconds
                if (landed <= t && (latest == null || landed > latest.time) && hasGem(i, cycle)) {
                    latest = SceneLanding(landed)
                }
            }
        }
        return latest
    }

    /**
     * Which beat hook [i] crosses the middle on, on [cycle]. Hooks cross one per beat, in order of
     * cycle·hooks − i, so this counts beats.
     */
    private fun beat(i: Int, cycle: Int): Int = cycle * hooks - i

    /** Hooks on the pattern's gaps come by empty. */
    fun hasGem(i: Int, cycle: Int): Boolean = DropPattern[Math.floorMod(beat(i, cycle), DropPattern.size)]

    /** Gems take the colors in turn. */
    private fun colorIndex(i: Int, cycle: Int): Int = Math.floorMod(beat(i, cycle), GemColors.size)

    fun colorOf(i: Int, cycle: Int): Color = GemColors[colorIndex(i, cycle)]
}

/** Seconds between gems landing within a burst. */
internal const val BEAT_SECONDS = 0.3f

/**
 * Which beats drop a gem: short bursts with pauses between them, the bursts and pauses of
 * different lengths so the rhythm doesn't feel like a metronome. About 14 seconds before it repeats.
 */
internal val DropPattern: BooleanArray = listOf(
    3 to 3, 2 to 5, 4 to 4, 1 to 3, 3 to 6, 2 to 3, 3 to 4,
).flatMap { (on, off) -> List(on) { true } + List(off) { false } }.toBooleanArray()

/** A gem landing, at [time] in scene seconds. */
internal data class SceneLanding(val time: Float)

/** A gem at ([x], [y]) (its center), turned by [angle] degrees. [x0] is its hook's place on the wire. */
internal data class SceneGem(val x: Float, val y: Float, val color: Color, val angle: Float, val hanging: Boolean, val x0: Float)

private fun DrawScope.drawWire(layout: SceneLayout, t: Float, palette: DualPalette, running: Boolean) {
    val wireY = layout.wireY.toPx()
    val metal = if (palette.isDark) Color(0xFF8D93A0) else Color(0xFFB9B4A4)
    // The wire, with a soft shine along it.
    drawRect(metal, topLeft = Offset(0f, wireY - 1.5.dp.toPx()), size = Size(size.width, 3.dp.toPx()))
    drawRect(Color.White.copy(alpha = 0.35f), topLeft = Offset(0f, wireY - 1.5.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
    // Hooks: a bead on the wire and a short chain.
    val bead = layout.gem.toPx() * 0.16f
    for (x in layout.hookXs(t)) {
        val px = x.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(Color.White, DualAccents.Accent), Offset(px - bead * 0.3f, wireY - bead * 0.3f), bead * 1.4f), bead, Offset(px, wireY))
        for (k in 1..2) drawCircle(metal, bead * 0.38f, Offset(px, wireY + bead * (1.2f + k * 0.9f)))
    }
    val g = layout.gem.toPx()
    // Stopped (paused, finished or waiting): no gem hangs frozen in mid-fall.
    for (gem in layout.gems(t)) {
        if (!running && !gem.hanging) continue
        val center = Offset(gem.x.dp.toPx(), gem.y.dp.toPx())
        rotate(gem.angle, pivot = if (gem.hanging) Offset(center.x, wireY) else center) {
            drawGem(center, g, gem.color)
        }
    }
}

/** A glossy candy-like gem: a rounded square with a light top, a dark bottom and a shine. */
private fun DrawScope.drawGem(center: Offset, size: Float, color: Color) {
    val topLeft = Offset(center.x - size / 2, center.y - size / 2)
    val corner = CornerRadius(size * 0.32f)
    drawRoundRect(Color.Black.copy(alpha = 0.18f), topLeft + Offset(0f, size * 0.08f), Size(size, size), corner)
    drawRoundRect(
        Brush.verticalGradient(
            listOf(lerpColor(color, Color.White, 0.45f), color, lerpColor(color, Color.Black, 0.25f)),
            startY = topLeft.y,
            endY = topLeft.y + size,
        ),
        topLeft,
        Size(size, size),
        corner,
    )
    drawRoundRect(
        Color.White.copy(alpha = 0.55f),
        topLeft + Offset(size * 0.16f, size * 0.1f),
        Size(size * 0.5f, size * 0.24f),
        CornerRadius(size * 0.12f),
    )
}

private fun lerpColor(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f)

/** The game's tile, washed out until the purple fill rises over it, with a wavy top. */
@Composable
private fun FillingTile(size: Dp, progress: Float, t: Float, pulse: Float, art: @Composable () -> Unit) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(size * 0.2f)
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = 1f + 0.06f * pulse
                scaleY = 1f - 0.05f * pulse
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }
            .chiclet(palette, shape)
            .padding(size * 0.07f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(size * 0.14f))
                .background(Color(0xFF111318))
                .drawWithContent {
                    drawContent()
                    val w = this.size.width
                    val h = this.size.height
                    val level = h * (1f - progress.coerceIn(0f, 1f))
                    val amp = if (progress in 0.01f..0.99f) 3.dp.toPx() else 0f
                    // One wavy surface line, shared by the veil above it and the glow below it.
                    val steps = 24
                    val surface = List(steps + 1) { s ->
                        val x = w * s / steps
                        Offset(x, level + amp * sin(x / w * 3f * PI.toFloat() + t * 4f))
                    }
                    val veil = Path().apply {
                        moveTo(surface.first().x, surface.first().y)
                        surface.forEach { lineTo(it.x, it.y) }
                        lineTo(w, 0f)
                        lineTo(0f, 0f)
                        close()
                    }
                    val fill = Path().apply {
                        moveTo(surface.first().x, surface.first().y)
                        surface.forEach { lineTo(it.x, it.y) }
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    // Not downloaded yet: veiled.
                    drawPath(veil, palette.background.copy(alpha = 0.62f))
                    // The fill: a purple tint over what's done, brightest at the surface.
                    drawPath(
                        fill,
                        Brush.verticalGradient(
                            listOf(DualAccents.AccentGlow.copy(alpha = 0.55f), DualAccents.Accent.copy(alpha = 0.25f), Color.Transparent),
                            startY = level - amp,
                            endY = level + h * 0.35f,
                        ),
                    )
                }
                .gloss(),
            contentAlignment = Alignment.Center,
        ) { art() }
    }
}

/** A slim glossy bar; with no known size, a stripe sweeps along it. */
@Composable
private fun ProgressBar(progress: Float?, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(palette.inset)
            .border(1.dp, palette.insetBorder, shape),
    ) {
        Box(
            Modifier
                .fillMaxWidth((progress ?: 0f).coerceIn(0f, 1f))
                .height(10.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep))),
        )
    }
}
