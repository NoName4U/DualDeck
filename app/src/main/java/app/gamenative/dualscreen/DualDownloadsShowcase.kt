package app.gamenative.dualscreen

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.ui.data.DownloadItemState
import app.gamenative.ui.data.DownloadItemStatus
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage

/** The download to show off: the one downloading, else one waiting to resume. */
fun showcaseDownload(items: Collection<DownloadItemState>): DownloadItemState? =
    items.firstOrNull { it.status == DownloadItemStatus.DOWNLOADING } ?: items.firstOrNull { it.canResume }

/** The downloads waiting their turn after [current], in queue order. */
fun queuedDownloads(items: Collection<DownloadItemState>, current: DownloadItemState?): List<DownloadItemState> =
    items.filter { it.uniqueId != current?.uniqueId && (it.canResume || it.status == DownloadItemStatus.PAUSED) }

/**
 * The Downloads page's animation: [item]'s tile filling up as it downloads, with the games
 * [queue]d after it waiting in a row along the bottom. Tapping a waiting game calls [onPick],
 * which starts it first.
 */
@Composable
fun DualDownloadsShowcase(
    item: DownloadItemState,
    queue: List<DownloadItemState> = emptyList(),
    onPick: (DownloadItemState) -> Unit = {},
    modifier: Modifier = Modifier,
) {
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
        footer = if (queue.isEmpty()) null else ({ UpNext(queue, items, onPick) }),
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

/** "Up next": small tiles for the queued games, a few at most, then "+3". */
@Composable
private fun UpNext(
    queue: List<DownloadItemState>,
    library: List<app.gamenative.data.LibraryItem>,
    onPick: (DownloadItemState) -> Unit,
) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.dualdeck_download_up_next),
            color = palette.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            queue.take(MAX_SHOWN).forEach { waiting ->
                val game = library.firstOrNull { it.appId == waiting.uniqueId }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (game != null) {
                        ChicletTile(game, 46.dp, highlighted = false, opened = false, ring = DualAccents.Accent, onClick = { onPick(waiting) })
                    } else {
                        Box(
                            Modifier.size(46.dp).chiclet(palette, RoundedCornerShape(10.dp))
                                .clickable { onPick(waiting) }.padding(4.dp)
                                .clip(RoundedCornerShape(7.dp)).background(Color(0xFF111318)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (waiting.iconUrl.isNotEmpty()) {
                                CoilImage(
                                    imageModel = { waiting.iconUrl },
                                    imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(waiting.gameName.take(1), color = Color.White, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                    waiting.progress?.let {
                        Text("${(it * 100).toInt()}%", color = palette.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (queue.size > MAX_SHOWN) {
                Text("+${queue.size - MAX_SHOWN}", color = palette.muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

private const val MAX_SHOWN = 5
