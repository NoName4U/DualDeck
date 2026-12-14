package app.gamenative.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.ui.util.NavigateSoundOnFocusGain

/**
 * True inside the top screen's settings on two screens: settings tiles draw as 3DS-style pill
 * rows there instead of stock Android rows.
 */
val LocalDualSettingsStyle = staticCompositionLocalOf { false }

/**
 * The top screen of a dual-screen settings page, 3DS-style: a glossy header with the page's
 * badge, title and position, over the striped background, and [content] as pill rows.
 */
@Composable
fun DualSettingsTop(
    title: String,
    icon: ImageVector,
    position: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    DualMaterialTheme {
        val palette = LocalDualPalette.current
            Column(modifier.fillMaxSize().dualStripes(palette)) {
                Row(
                    Modifier.fillMaxWidth().height(60.dp).glossyBar(palette).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                            .gloss(0.7f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        title,
                        color = palette.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(position, color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
                CompositionLocalProvider(LocalDualSettingsStyle provides true) {
                    content()
                }
            }
    }
}

/** True on the top screen's game page while two screens are up: it draws in the 3DS style. */
val LocalDualPage = staticCompositionLocalOf { false }

/**
 * The 3DS look for stock Material content: the palette, the rounded font everywhere, and the
 * logo's violet as the primary color.
 */
@Composable
fun DualMaterialTheme(content: @Composable () -> Unit) {
    DualThemeProvider {
        val palette = LocalDualPalette.current
        val base = MaterialTheme.typography
        val typography = remember(base) {
            fun TextStyle.rounded() = copy(fontFamily = DualFont)
            Typography(
                displayLarge = base.displayLarge.rounded(), displayMedium = base.displayMedium.rounded(),
                displaySmall = base.displaySmall.rounded(), headlineLarge = base.headlineLarge.rounded(),
                headlineMedium = base.headlineMedium.rounded(), headlineSmall = base.headlineSmall.rounded(),
                titleLarge = base.titleLarge.rounded(), titleMedium = base.titleMedium.rounded(),
                titleSmall = base.titleSmall.rounded(), bodyLarge = base.bodyLarge.rounded(),
                bodyMedium = base.bodyMedium.rounded(), bodySmall = base.bodySmall.rounded(),
                labelLarge = base.labelLarge.rounded(), labelMedium = base.labelMedium.rounded(),
                labelSmall = base.labelSmall.rounded(),
            )
        }
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                primary = DualAccents.AccentLight,
                onPrimary = Color.White,
                primaryContainer = DualAccents.AccentDeep,
                onPrimaryContainer = Color.White,
                secondary = DualAccents.AccentLight,
                tertiary = DualAccents.AccentLight,
                background = palette.background,
                onBackground = palette.text,
                surface = palette.background,
                onSurface = palette.text,
                surfaceVariant = palette.tileMid,
                onSurfaceVariant = palette.muted,
                surfaceContainer = palette.tileMid,
                surfaceContainerHigh = palette.tileMid,
                surfaceContainerHighest = palette.tileTop,
                surfaceContainerLow = palette.tileBottom,
                outline = palette.tileBorder,
                outlineVariant = palette.insetBorder,
            ),
            typography = typography,
            content = content,
        )
    }
}

/**
 * One setting as a 3DS-style pill: glossy, rounded, with the title in bold and its value or
 * switch on the right. The focused row gets the blinking violet ring.
 */
@Composable
fun DualSettingsRow(
    title: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    subtitle: @Composable (() -> Unit)?,
    icon: @Composable (() -> Unit)?,
    action: @Composable (() -> Unit)?,
) {
    val palette = LocalDualPalette.current
    var focused by remember { mutableStateOf(false) }
    NavigateSoundOnFocusGain(focused)
    val ring = rememberBlink()
    // A fixed radius of half the minimum height: a one-line row is a full pill, and a taller row (a long
    // description) keeps the same rounded ends instead of curving into its text.
    val shape = RoundedCornerShape(RowMinHeight / 2)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .then(if (focused) Modifier.border(3.dp, ring, RoundedCornerShape(RowMinHeight / 2 + 4.dp)) else Modifier)
            .padding(4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = RowMinHeight)
                .chiclet(palette, shape)
                .onFocusChanged { focused = it.hasFocus }
                .then(modifier)
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .alpha(if (enabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) {
                CompositionLocalProvider(LocalContentColor provides DualAccents.AccentLight) {
                    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { icon() }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CompositionLocalProvider(
                    LocalContentColor provides palette.text,
                    LocalTextStyle provides LocalTextStyle.current.copy(
                        color = palette.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                ) { title() }
                if (subtitle != null) {
                    CompositionLocalProvider(
                        LocalContentColor provides palette.muted,
                        LocalTextStyle provides LocalTextStyle.current.copy(
                            color = palette.muted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 17.sp,
                        ),
                    ) { subtitle() }
                }
            }
            if (action != null) {
                CompositionLocalProvider(
                    LocalContentColor provides DualAccents.AccentLight,
                    LocalTextStyle provides LocalTextStyle.current.copy(
                        color = DualAccents.AccentLight,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                ) { action() }
            }
        }
    }
}

private val RowMinHeight = 58.dp

/** The 3DS-style OFF | ON switch of a setting row. It shows the state; the row toggles it. */
@Composable
fun DualToggle(checked: Boolean, enabled: Boolean) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .width(128.dp)
            .height(36.dp)
            .clip(shape)
            .background(palette.inset)
            .border(1.dp, palette.insetBorder, shape)
            .padding(3.dp)
            .alpha(if (enabled) 1f else 0.5f),
    ) {
        listOf("OFF" to !checked, "ON" to checked).forEach { (label, on) ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .then(
                        if (on) {
                            Modifier
                                .background(
                                    if (label == "ON") {
                                        Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep))
                                    } else {
                                        Brush.verticalGradient(listOf(palette.tileTop, palette.tileBottom))
                                    },
                                )
                                .gloss(0.6f)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = when {
                        on && label == "ON" -> Color.White
                        on -> palette.text
                        else -> palette.muted
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

/**
 * A recessed 3DS-style panel for a page's main content: the dark inset with a thin rim, and
 * Material content inside drawn in the 3DS palette and font.
 */
@Composable
fun DualInsetPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(palette.inset)
            .border(1.5.dp, palette.insetBorder, shape),
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.text) { content() }
    }
}
