package app.gamenative.dualscreen

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.ui.data.DownloadItemState
import app.gamenative.ui.data.DownloadItemStatus
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage

/** The download to show off: the one downloading, else one waiting to resume. */
fun showcaseDownload(items: Collection<DownloadItemState>): DownloadItemState? =
    items.firstOrNull { it.status == DownloadItemStatus.DOWNLOADING } ?: items.firstOrNull { it.canResume }

/** The Downloads page's animation: [item]'s tile filling up as it downloads. */
@Composable
fun DualDownloadsShowcase(item: DownloadItemState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val items by DualScreenLibrary.items.collectAsState()
    val game = items.firstOrNull { it.appId == item.uniqueId }
    val running = item.status == DownloadItemStatus.DOWNLOADING
    val percent = item.progress?.let { (it * 100).toInt() }
    val parts = buildList {
        if (!running) add(stringResource(R.string.dualdeck_download_paused))
        if (percent != null) add("$percent%")
        val done = item.bytesDownloaded
        val total = item.bytesTotal
        if (done != null && total != null && total > 0) {
            add(
                stringResource(
                    R.string.dualdeck_download_of,
                    Formatter.formatShortFileSize(context, done),
                    Formatter.formatShortFileSize(context, total),
                ),
            )
        }
        val eta = item.etaMs
        if (running && eta != null && eta > 0) {
            val minutes = (eta / 60_000).toInt()
            add(
                if (minutes < 1) {
                    stringResource(R.string.dualdeck_download_eta_soon)
                } else {
                    stringResource(R.string.dualdeck_download_eta, minutes)
                },
            )
        }
    }
    DualDownloadScene(
        progress = item.progress,
        running = running,
        title = item.gameName,
        detail = parts.joinToString("  ·  "),
        modifier = modifier,
    ) {
        if (game != null) {
            val backdrop = game.heroImageUrl.ifEmpty { game.capsuleImageUrl }.ifEmpty { game.headerImageUrl }
            val logo = rememberLogo(game)
            if (backdrop.isNotEmpty()) {
                SoftArt(backdrop, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
            }
            if (logo.isNotEmpty()) {
                LogoImage(logo, game, 160.dp, Modifier.fillMaxSize().padding(10.dp))
            } else {
                BannerOrName(game, 160.dp)
            }
        } else if (item.iconUrl.isNotEmpty()) {
            CoilImage(
                imageModel = { item.iconUrl },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            TileName(item.gameName, 160.dp)
        }
    }
}
