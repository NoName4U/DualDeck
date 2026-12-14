package app.gamenative.dualscreen

import android.text.format.DateUtils
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.gamenative.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import app.gamenative.data.GameCompatibilityStatus
import app.gamenative.data.GameSource
import app.gamenative.data.LibraryItem
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage

/**
 * The top screen of the 3DS-style home: a status bar, and the highlighted game's wide cover
 * floating over the striped background, with its name and play time under it.
 */
@Composable
fun DualScreenHero(modifier: Modifier = Modifier) {
    DualThemeProvider { HeroContent(modifier) }
}

@Composable
private fun HeroContent(modifier: Modifier) {
    val palette = LocalDualPalette.current
    val items by DualScreenLibrary.items.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val tabLabel by DualScreenLibrary.tabLabel.collectAsState()
    val installedOnly by DualScreenLibrary.installedOnly.collectAsState()
    val playtimes by DualScreenLibrary.steamPlaytimes.collectAsState()
    val games = DualScreenLibrary.games(items)
    val game = games.getOrNull(focusedIndex)

    BoxWithConstraints(modifier.fillMaxSize().dualStripes(palette)) {
        // Scale the mockup's 960×540 layout to the screen.
        val u = min(maxWidth / 960f, maxHeight / 540f)
        Column(Modifier.fillMaxSize()) {
            DualStatusBar(
                if (installedOnly) "$tabLabel · ${stringResource(R.string.dualdeck_installed_short)}" else tabLabel,
                u,
            )
            val options by DualScreenLibrary.optionsTop.collectAsState()
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val openOptions = options
                if (openOptions != null) {
                    DualOptionsTop(openOptions, games, u)
                } else if (game == null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingLogo(u)
                        Spacer(Modifier.height(u * 26))
                        Text(
                            stringResource(R.string.dualdeck_library_empty),
                            color = palette.muted,
                            fontSize = (u.value * 20).sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Column(
                        Modifier.clickable { DualScreenLibrary.openRequests.tryEmit(game) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FloatingCover(game, u)
                        Spacer(Modifier.height(u * 26))
                        Text(
                            game.name,
                            color = palette.text,
                            fontSize = (u.value * 34).sp,
                            lineHeight = (u.value * 38).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(u * 760),
                        )
                        Spacer(Modifier.height(u * 6))
                        Text(
                            subtitle(game, if (game.gameSource == GameSource.STEAM) playtimes[game.gameId] else null),
                            color = palette.muted,
                            fontSize = (u.value * 17).sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(u * 760),
                        )
                    }
                }
            }
            Spacer(Modifier.height(u * 44))
        }
        // L/R: switch stores, as on the mockup.
        ShoulderTag("L  ‹", u, Modifier.align(Alignment.BottomStart)) { DualScreenLibrary.actions.onPreviousTab() }
        ShoulderTag("›  R", u, Modifier.align(Alignment.BottomEnd)) { DualScreenLibrary.actions.onNextTab() }
    }
}

/** With no game to show: the DualDeck logo floating like a cover, over the same floor glow. */
@Composable
private fun FloatingLogo(u: Dp) {
    val float by rememberInfiniteTransition(label = "logoFloat").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logoFloatValue",
    )
    Box(contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .padding(top = u * 196)
                .width(u * 300)
                .height(u * 30)
                .graphicsLayer { scaleX = 1f - 0.08f * float; alpha = 1f - 0.3f * float }
                .drawBehind {
                    drawOval(
                        Brush.radialGradient(
                            listOf(DualAccents.AccentGlow.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width / 2, size.height / 2),
                            radius = size.width / 2,
                        ),
                        size = Size(size.width, size.height),
                    )
                },
        )
        Image(
            painter = painterResource(R.drawable.dualdeck_splash_icon),
            contentDescription = null,
            modifier = Modifier
                .graphicsLayer { translationY = -(u * 8).toPx() * float }
                .size(u * 190),
        )
    }
}

/** The game's wide cover, floating gently, with a glow on the "floor" under it. */
@Composable
private fun FloatingCover(game: LibraryItem, u: Dp) {
    val palette = LocalDualPalette.current
    val float by rememberInfiniteTransition(label = "float").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatValue",
    )
    val shape = RoundedCornerShape(u * 20)
    Box(contentAlignment = Alignment.TopCenter) {
        // Floor glow.
        Box(
            Modifier
                .padding(top = u * 262)
                .width(u * 520)
                .height(u * 34)
                .graphicsLayer { scaleX = 1f - 0.06f * float; alpha = 1f - 0.3f * float }
                .drawBehind {
                    drawOval(
                        Brush.radialGradient(
                            listOf(Color(0x2E78AAEB), Color.Transparent),
                            center = Offset(size.width / 2, size.height / 2),
                            radius = size.width / 2,
                        ),
                        size = Size(size.width, size.height),
                    )
                },
        )
        Box(
            Modifier
                .graphicsLayer { translationY = -(u * 6).toPx() * float }
                .width(u * 580)
                .height(u * 271)
                .shadow(u * 18, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(palette.tileMid)
                .border(u * 1.5f, Color.White.copy(alpha = if (palette.isDark) 0.14f else 0.6f), shape)
                .gloss(),
            contentAlignment = Alignment.Center,
        ) {
            WideArt(game)
        }
    }
}

/** Steam's header art, or the logo over blurred art when there's none. */
@Composable
private fun WideArt(game: LibraryItem) {
    val header = game.headerImageUrl
    val fallback = @Composable {
        val art = game.heroImageUrl.ifEmpty { game.capsuleImageUrl }
        if (art.isNotEmpty()) {
            SoftArt(art, Modifier.fillMaxSize())
        }
        val logo = rememberLogo(game)
        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            if (logo.isNotEmpty()) {
                LogoImage(logo, game, 200.dp, Modifier.fillMaxSize())
            } else {
                TileName(game.name, 200.dp)
            }
        }
    }
    if (header.isNotEmpty()) {
        CoilImage(
            imageModel = { header },
            imageOptions = ImageOptions(contentScale = ContentScale.Crop),
            modifier = Modifier.fillMaxSize(),
            failure = { Box(Modifier.fillMaxSize()) { fallback() } },
        )
    } else {
        fallback()
    }
}

@Composable
private fun ShoulderTag(text: String, u: Dp, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalDualPalette.current
    Box(
        modifier
            .padding(u * 14)
            .height(u * 30)
            .chiclet(palette, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = u * 16),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = palette.muted, fontSize = (u.value * 15).sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** "Steam · 41 h played · Last played 2 days ago", or what's known of it. */
@Composable
private fun subtitle(game: LibraryItem, owned: app.gamenative.data.OwnedGames?): String {
    val parts = mutableListOf(sourceLabel(game.gameSource))
    compatibilityLabel(game.compatibilityStatus)?.let { parts += it.first }
    val minutes = owned?.playtimeForever ?: 0
    if (minutes > 0) parts += stringResource(R.string.dualdeck_hours_played, playTimeText(minutes))
    val last = owned?.rtimeLastPlayed ?: 0
    if (last > 0) parts += stringResource(R.string.dualdeck_last_played_when, lastPlayedText(last))
    if (!game.isInstalled) parts += stringResource(R.string.dualdeck_not_installed)
    return parts.joinToString("  ·  ")
}

@Composable
private fun lastPlayedText(epochSeconds: Int): String {
    if (epochSeconds <= 0) return stringResource(R.string.dualdeck_never)
    return DateUtils.getRelativeTimeSpanString(
        epochSeconds * 1000L,
        System.currentTimeMillis(),
        DateUtils.DAY_IN_MILLIS,
    ).toString()
}

@Composable
private fun playTimeText(minutes: Int): String =
    if (minutes <= 0) "—" else stringResource(R.string.dualdeck_hours, minutes / 60.0)

@Composable
private fun Chip(text: String, color: Color, u: Dp) {
    Text(
        text,
        color = color,
        fontSize = (u.value * 14).sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = u * 12, vertical = u * 6),
    )
}

private fun sourceLabel(source: GameSource): String = when (source) {
    GameSource.STEAM -> "Steam"
    GameSource.CUSTOM_GAME -> "Custom"
    GameSource.GOG -> "GOG"
    GameSource.EPIC -> "Epic"
    GameSource.AMAZON -> "Amazon"
    GameSource.EA -> "EA"
    GameSource.UBISOFT -> "Ubisoft"
}

@Composable
private fun compatibilityLabel(status: GameCompatibilityStatus?): Pair<String, Color>? = when (status) {
    GameCompatibilityStatus.RECOMMENDED -> stringResource(R.string.dualdeck_compat_recommended) to Color(0xFF4ADE80)
    GameCompatibilityStatus.COMPATIBLE -> stringResource(R.string.dualdeck_compat_works) to Color(0xFF4ADE80)
    GameCompatibilityStatus.GPU_COMPATIBLE -> stringResource(R.string.dualdeck_compat_gpu) to Color(0xFFFACC15)
    GameCompatibilityStatus.NOT_COMPATIBLE -> stringResource(R.string.dualdeck_compat_not) to Color(0xFFF87171)
    GameCompatibilityStatus.UNKNOWN, null -> null
}
