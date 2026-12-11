package app.gamenative.dualscreen

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.BatteryManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** The two looks of the 3DS-style screens. */
enum class DualThemeMode { OLED, CLASSIC }

/** Colors of the 3DS-style screens, in [DualThemeMode.OLED] (default) or [DualThemeMode.CLASSIC]. */
internal class DualPalette(
    val isDark: Boolean,
    val background: Color,
    val stripe: Color,
    val bubble: Color,
    val text: Color,
    val muted: Color,
    val barTop: Color,
    val barMid: Color,
    val barBottom: Color,
    val barLine: Color,
    val tileTop: Color,
    val tileMid: Color,
    val tileBottom: Color,
    val tileBorder: Color,
    val tileHighlight: Color,
    val inset: Color,
    val insetBorder: Color,
    val dots: Color,
    val emptySlot: Color,
)

internal object DualPalettes {
    val Oled = DualPalette(
        isDark = true,
        background = Color(0xFF000000),
        stripe = Color.White.copy(alpha = 0.03f),
        bubble = Color(0x5978AAEB),
        text = Color(0xFFF2F4F6),
        muted = Color(0xFF9AA3AE),
        barTop = Color(0xFF23252C),
        barMid = Color(0xFF15161A),
        barBottom = Color(0xFF0E0F12),
        barLine = Color(0xFF30333C),
        tileTop = Color(0xFF34363F),
        tileMid = Color(0xFF1C1D22),
        tileBottom = Color(0xFF121317),
        tileBorder = Color(0xFF3C3F49),
        tileHighlight = Color.White.copy(alpha = 0.16f),
        inset = Color(0xFF0B0C0F),
        insetBorder = Color(0xFF2A2C33),
        dots = Color(0xFF3A3D46),
        emptySlot = Color(0xFF0C0D10),
    )

    val Classic = DualPalette(
        isDark = false,
        background = Color(0xFFF7F4E6),
        stripe = Color.Black.copy(alpha = 0.035f),
        bubble = Color(0x595A8CC8),
        text = Color(0xFF3A3A38),
        muted = Color(0xFF7A7A72),
        barTop = Color(0xFFFFFFFF),
        barMid = Color(0xFFEDEBE3),
        barBottom = Color(0xFFDAD8CE),
        barLine = Color(0xFFC9C6BA),
        tileTop = Color(0xFFFFFFFF),
        tileMid = Color(0xFFEAE8E0),
        tileBottom = Color(0xFFD9D6CC),
        tileBorder = Color(0xFFC4C1B6),
        tileHighlight = Color.White.copy(alpha = 0.7f),
        inset = Color(0xFFFFFDF4),
        insetBorder = Color(0xFFD8D4C4),
        dots = Color(0xFFC9C5B4),
        emptySlot = Color(0xFFE9E6D8),
    )
}

/** Fixed accents, shared by both looks. */
internal object DualAccents {
    val Green = Color(0xFF41C95B)
    val GreenLight = Color(0xFF7BE38F)
    val PlayGreen = Color(0xFF2FA84F)
    val Blue = Color(0xFF2C9BE0)
    val BlueLight = Color(0xFF6CCBFF)
    val Orange = Color(0xFFF0A53A)
    val DownloadGreen = Color(0xFF3FBF6A)
    val FilterBlue = Color(0xFF2F9FE0)
    val Wrench = Color(0xFF8D93A0)
    val Sun = Color(0xFFF5C542)
}

internal val DualFont = FontFamily(
    Font(R.font.nunito_semibold, FontWeight.Normal),
    Font(R.font.nunito_semibold, FontWeight.Medium),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
    Font(R.font.nunito_extrabold, FontWeight.Black),
)

internal val LocalDualPalette = staticCompositionLocalOf { DualPalettes.Oled }

/** Gives [content] the 3DS-style palette (following the saved theme) and the rounded font. */
@Composable
fun DualThemeProvider(content: @Composable () -> Unit) {
    val mode by DualScreenLibrary.theme.collectAsState()
    val palette = if (mode == DualThemeMode.CLASSIC) DualPalettes.Classic else DualPalettes.Oled
    CompositionLocalProvider(
        LocalDualPalette provides palette,
        LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = DualFont, color = palette.text),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Surfaces
// ---------------------------------------------------------------------------------------------

/** The 3DS menu's faint horizontal stripes. */
internal fun Modifier.dualStripes(palette: DualPalette): Modifier = drawBehind {
    drawRect(palette.background)
    val step = 6.dp.toPx()
    val line = 2.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawRect(palette.stripe, topLeft = Offset(0f, y), size = Size(size.width, line))
        y += step
    }
}

/** A glossy bar, like the 3DS menu's toolbars. */
internal fun Modifier.glossyBar(palette: DualPalette, lineOnTop: Boolean = false): Modifier =
    background(Brush.verticalGradient(listOf(palette.barTop, palette.barMid, palette.barBottom)))
        .drawBehind {
            val y = if (lineOnTop) 0f else size.height - 1.dp.toPx()
            drawRect(palette.barLine, topLeft = Offset(0f, y), size = Size(size.width, 1.dp.toPx()))
        }

/** A raised, glossy "chiclet": the frame of tiles and buttons. */
internal fun Modifier.chiclet(palette: DualPalette, shape: Shape): Modifier =
    clip(shape)
        .background(Brush.verticalGradient(listOf(palette.tileTop, palette.tileMid, palette.tileBottom)))
        .border(1.dp, palette.tileBorder, shape)
        .drawWithContent {
            drawContent()
            // Inset highlight along the top edge.
            drawRect(
                Brush.verticalGradient(listOf(palette.tileHighlight, Color.Transparent), endY = 3.dp.toPx()),
                size = Size(size.width, 3.dp.toPx()),
            )
        }

/** The gloss across the top of art, as on 3DS icons. */
internal fun Modifier.gloss(strength: Float = 1f): Modifier = drawWithContent {
    drawContent()
    val h = size.height * 0.46f
    drawRect(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.22f * strength), Color.White.copy(alpha = 0.05f * strength)),
            endY = h,
        ),
        size = Size(size.width, h),
    )
}

/** A 3DS-style dotted divider. */
@Composable
internal fun DottedDivider(modifier: Modifier = Modifier) {
    val palette = LocalDualPalette.current
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        drawLine(
            palette.dots,
            Offset(0f, size.height / 2),
            Offset(size.width, size.height / 2),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.dp.toPx())),
        )
    }
}

/** The blinking green of the 3DS's selection ring. */
@Composable
internal fun rememberBlink(): Color {
    val t by rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "blinkValue",
    )
    return androidx.compose.ui.graphics.lerp(DualAccents.Green, DualAccents.GreenLight, t)
}

/** Soap bubbles drifting up behind the menu. */
@Composable
internal fun Bubbles(modifier: Modifier = Modifier) {
    val palette = LocalDualPalette.current
    val t by rememberInfiniteTransition(label = "bubbles").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing)),
        label = "bubbleDrift",
    )
    // x (fraction), start y (fraction), radius (fraction of height), speed.
    val bubbles = remember {
        listOf(
            floatArrayOf(0.08f, 0.85f, 0.09f, 1f),
            floatArrayOf(0.22f, 0.35f, 0.05f, 2f),
            floatArrayOf(0.86f, 0.70f, 0.12f, 1f),
            floatArrayOf(0.70f, 0.20f, 0.04f, 3f),
            floatArrayOf(0.95f, 0.30f, 0.06f, 2f),
            floatArrayOf(0.40f, 0.95f, 0.035f, 3f),
        )
    }
    Canvas(modifier.fillMaxSize()) {
        bubbles.forEach { (x, y0, r, speed) ->
            val radius = r * size.height
            val travel = size.height + radius * 4
            val y = ((y0 * size.height - t * speed * travel) % travel + travel) % travel - radius * 2
            val center = Offset(x * size.width, y)
            drawCircle(palette.bubble, radius, center, style = Stroke(1.5.dp.toPx()))
            drawCircle(
                Color.White.copy(alpha = if (palette.isDark) 0.10f else 0.35f),
                radius * 0.22f,
                center + Offset(-radius * 0.4f, -radius * 0.4f),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Status bar
// ---------------------------------------------------------------------------------------------

/** The 3DS-style status bar: connection, store, date and time, battery. [u] scales it. */
@Composable
internal fun DualStatusBar(store: String, u: Dp, modifier: Modifier = Modifier) {
    val palette = LocalDualPalette.current
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            readBattery(context)?.let { (level, plugged) ->
                battery = level
                charging = plugged
            }
            online = isOnline(context)
            delay(15_000)
        }
    }
    Row(
        modifier.fillMaxWidth().height(u * 40).padding(horizontal = u * 18),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 10),
    ) {
        SignalBars(online, u)
        Pill(
            if (online) "Online" else "Offline",
            if (online) Brush.verticalGradient(listOf(DualAccents.BlueLight, DualAccents.Blue))
            else Brush.verticalGradient(listOf(Color(0xFF8D93A0), Color(0xFF5A5D66))),
            u,
        )
        if (store.isNotEmpty()) {
            Pill(store, Brush.verticalGradient(listOf(palette.tileTop, palette.tileBottom)), u, textColor = palette.text)
        }
        Spacer(Modifier.weight(1f))
        Text(
            SimpleDateFormat("M/d (EEE)  HH:mm", Locale.getDefault()).format(Date(now)),
            color = palette.text,
            fontSize = (u.value * 17).sp,
            fontWeight = FontWeight.Bold,
        )
        if (battery >= 0) BatteryIcon(battery, charging, u)
    }
}

@Composable
private fun Pill(text: String, brush: Brush, u: Dp, textColor: Color = Color.White) {
    Box(
        Modifier.height(u * 24).clip(RoundedCornerShape(50)).background(brush).padding(horizontal = u * 12),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, fontSize = (u.value * 13).sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun SignalBars(online: Boolean, u: Dp) {
    val palette = LocalDualPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(u * 2), verticalAlignment = Alignment.Bottom) {
        listOf(6, 10, 14, 18).forEach { h ->
            Box(
                Modifier
                    .width(u * 4)
                    .height(u * h)
                    .clip(RoundedCornerShape(u * 1))
                    .background(if (online) DualAccents.Blue else palette.dots),
            )
        }
    }
}

@Composable
private fun BatteryIcon(level: Int, charging: Boolean, u: Dp) {
    val palette = LocalDualPalette.current
    val fill = when {
        charging -> DualAccents.Green
        level <= 15 -> Color(0xFFE5484D)
        else -> DualAccents.Blue
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(
            Modifier
                .width(u * 34)
                .height(u * 17)
                .border(u * 2, palette.muted, RoundedCornerShape(u * 4))
                .padding(u * 3),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(maxWidth * (level.coerceIn(0, 100) / 100f))
                    .clip(RoundedCornerShape(u * 1.5f))
                    .background(fill),
            )
        }
        Box(Modifier.offset(x = u * 1).width(u * 3).height(u * 7).background(palette.muted))
    }
}

private fun readBattery(context: Context): Pair<Int, Boolean>? = runCatching {
    val intent: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    if (level < 0) return null
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    level * 100 / scale to plugged
}.getOrNull()

private fun isOnline(context: Context): Boolean = runCatching {
    context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null
}.getOrDefault(true)

/** A round, glossy 3DS-style button: a chiclet with a label. */
@Composable
internal fun GlossyButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    onClick: () -> Unit,
) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(44.dp)
            .then(
                if (color != null) {
                    Modifier
                        .clip(shape)
                        .background(Brush.verticalGradient(listOf(color.lighten(0.25f), color, color.darken(0.2f))))
                        .border(1.dp, color.darken(0.35f), shape)
                        .gloss(0.8f)
                } else {
                    Modifier.chiclet(palette, shape)
                },
            )
            .clickableNoRipple(onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (color != null) Color.White else palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/** The 3DS's grey "ⓧ Close" bar along the bottom of a screen. */
@Composable
internal fun CloseBar(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF5A5D66), Color(0xFF3B3D44))))
            .gloss(0.5f)
            .clickableNoRipple(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text("B", color = Color(0xFF3B3D44), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

internal fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

internal fun Color.lighten(f: Float) = androidx.compose.ui.graphics.lerp(this, Color.White, f)
internal fun Color.darken(f: Float) = androidx.compose.ui.graphics.lerp(this, Color.Black, f)
