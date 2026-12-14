package app.gamenative.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.data.LibraryItem

/** What the top screen shows while the options are open on the bottom screen. */
data class DualOptionsTopInfo(
    val title: String,
    val summary: String,
    val rows: List<Row>,
    val focusedLabel: String,
    val focusedSelected: Boolean,
) {
    /** One group of choices: its name, what's picked in it, and whether the highlight is in it. */
    data class Row(val title: String, val picked: List<String>, val focused: Boolean)
}

/**
 * The top screen with the options open: the current setup on the left, the games it gives on
 * the right (they change as choices are tapped below), and what the highlighted choice does.
 */
@Composable
internal fun DualOptionsTop(info: DualOptionsTopInfo, games: List<LibraryItem>, u: Dp) {
    val palette = LocalDualPalette.current
    val blink = rememberBlink()
    Column(Modifier.fillMaxSize().padding(horizontal = u * 28, vertical = u * 14)) {
        // Header: badge, title, how many games match.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(u * 44)
                    .clip(RoundedCornerShape(u * 13))
                    .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                    .gloss(0.7f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = Color.White, modifier = Modifier.size(u * 26))
            }
            Spacer(Modifier.width(u * 14))
            Text(
                info.title,
                color = palette.text,
                fontSize = (u.value * 28).sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            Text(info.summary, color = DualAccents.AccentLight, fontSize = (u.value * 20).sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(u * 12))
        DottedDivider()
        Spacer(Modifier.height(u * 12))

        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 22)) {
            // Current setup.
            Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(u * 8)) {
                info.rows.forEach { row ->
                    val shape = RoundedCornerShape(50)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (row.focused) Modifier.border(u * 3, blink, shape) else Modifier)
                            .padding(u * 3)
                            .chiclet(palette, shape)
                            .padding(horizontal = u * 18, vertical = u * 9),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.title,
                            color = if (row.focused) DualAccents.AccentLight else palette.muted,
                            fontSize = (u.value * 15).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            modifier = Modifier.width(u * 150),
                        )
                        Text(
                            row.picked.ifEmpty { listOf(stringResource(R.string.dualdeck_options_any)) }.joinToString(" · "),
                            color = if (row.picked.isEmpty()) palette.muted else palette.text,
                            fontSize = (u.value * 16).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // The games these choices give.
            Column(Modifier.weight(0.9f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(u * 8)) {
                Text(
                    stringResource(R.string.dualdeck_options_preview),
                    color = palette.muted,
                    fontSize = (u.value * 15).sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (games.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(u * 16)).background(palette.inset),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.dualdeck_options_no_match),
                            color = palette.muted,
                            fontSize = (u.value * 16).sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    games.take(PREVIEW_COUNT).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(u * 8)) {
                            pair.forEach { game -> PreviewTile(game, u, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(u * 10))
        // What the highlighted choice does, and the buttons.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    if (info.focusedSelected) R.string.dualdeck_options_hint_off else R.string.dualdeck_options_hint_on,
                    info.focusedLabel,
                ),
                color = palette.text,
                fontSize = (u.value * 16).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.dualdeck_options_buttons),
                color = palette.muted,
                fontSize = (u.value * 15).sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun PreviewTile(game: LibraryItem, u: Dp, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(u * 12)
    Box(
        modifier
            .aspectRatio(460f / 215f)
            .clip(shape)
            .background(palette.tileMid)
            .border(u * 1.5f, palette.tileBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        BannerOrName(game, u * 180)
    }
}

private const val PREVIEW_COUNT = 6
