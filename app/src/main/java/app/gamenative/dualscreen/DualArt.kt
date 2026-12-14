package app.gamenative.dualscreen

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.data.GameSource
import app.gamenative.data.LibraryItem
import app.gamenative.service.SteamService
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import com.skydoves.landscapist.coil.CoilImageState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Game art for the 3DS-style screens: logos, banners and names.

@Composable
internal fun TileName(name: String, size: Dp) {
    Text(
        name,
        color = Color.White,
        fontSize = (size.value * 0.13f).coerceIn(10f, 18f).sp,
        fontWeight = FontWeight.Bold,
        lineHeight = (size.value * 0.15f).coerceIn(12f, 21f).sp,
        textAlign = TextAlign.Center,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 8f)),
        modifier = Modifier.padding(8.dp),
    )
}

/**
 * A logo, with a soft light glow behind it when the logo is dark (black lettering would vanish
 * on the dark tiles). If the logo can't load, the name stands in.
 */
@Composable
internal fun LogoImage(url: String, game: LibraryItem, size: Dp, modifier: Modifier) {
    val look = DualScreenLibrary.logoLooks[url]
    if (look == LogoLook.EMPTY) {
        // Some games' Steam logo is a blank placeholder, with the logo painted into their art
        // instead. Their banner carries the logo, so show that.
        BannerOrName(game, size)
        return
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (look == LogoLook.DARK) {
            // A soft light patch behind a dark logo, so it reads on the dark tile. Drawn, not
            // blurred: a live blur on every tile made the screens slow to redraw.
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                            center = center,
                            radius = maxOf(this.size.width, this.size.height) * 0.55f,
                        ),
                    )
                },
            )
        }
        CoilImage(
            imageModel = { url },
            imageOptions = ImageOptions(contentScale = ContentScale.Fit),
            modifier = Modifier.fillMaxSize(),
            onImageStateChanged = { state ->
                if (state is CoilImageState.Success && url !in DualScreenLibrary.logoLooks) {
                    DualScreenLibrary.logoLooks[url] = lookOf(state.drawable)
                }
            },
            failure = { BannerOrName(game, size) },
        )
    }
}

@Composable
internal fun BannerOrName(game: LibraryItem, size: Dp) {
    if (game.headerImageUrl.isNotEmpty()) {
        CoilImage(
            imageModel = { game.headerImageUrl },
            imageOptions = ImageOptions(contentScale = ContentScale.Fit),
            modifier = Modifier.fillMaxSize(),
            failure = { TileName(game.name, size) },
        )
    } else {
        TileName(game.name, size)
    }
}

/** Whether a logo's visible pixels are mostly dark, or there are none at all. */
internal fun lookOf(drawable: Drawable?): LogoLook {
    val source = (drawable as? BitmapDrawable)?.bitmap ?: return LogoLook.NORMAL
    return runCatching {
        val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        val small = Bitmap.createScaledBitmap(soft, 64, maxOf(1, 64 * soft.height / maxOf(1, soft.width)), true)
        var total = 0.0
        var counted = 0
        for (y in 0 until small.height) {
            for (x in 0 until small.width) {
                val c = small.getPixel(x, y)
                if (android.graphics.Color.alpha(c) < 128) continue
                total += (0.2126 * android.graphics.Color.red(c) + 0.7152 * android.graphics.Color.green(c) +
                    0.0722 * android.graphics.Color.blue(c)) / 255.0
                counted++
            }
        }
        when {
            counted < 4 -> LogoLook.EMPTY
            total / counted < 0.3 -> LogoLook.DARK
            else -> LogoLook.NORMAL
        }
    }.getOrDefault(LogoLook.NORMAL)
}

/** The game's logo art. For Steam it's looked up once per game and remembered. */
@Composable
internal fun rememberLogo(game: LibraryItem): String {
    if (game.gameSource != GameSource.STEAM) return game.logoImageUrl
    val id = game.gameId
    val cached = DualScreenLibrary.steamLogos[id]
    LaunchedEffect(id) {
        if (DualScreenLibrary.steamLogos[id] == null) {
            DualScreenLibrary.steamLogos[id] = withContext(Dispatchers.IO) {
                runCatching { SteamService.getAppInfoOf(id)?.getLogoUrl() }.getOrNull().orEmpty()
            }
        }
    }
    return cached.orEmpty()
}

/**
 * A game's art, soft-focused: drawn from a tiny copy stretched to fit, which looks blurred but
 * costs nothing to redraw (a live blur on every tile made both screens slow).
 */
@Composable
internal fun SoftArt(url: String, modifier: Modifier) {
    val context = LocalContext.current
    CoilImage(
        imageRequest = {
            ImageRequest.Builder(context)
                .data(url)
                .size(SOFT_ART_PX)
                .build()
        },
        imageOptions = ImageOptions(contentScale = ContentScale.Crop),
        modifier = modifier,
    )
}

private const val SOFT_ART_PX = 20
