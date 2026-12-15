package app.gamenative.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.data.GameSource
import app.gamenative.data.LibraryItem
import kotlinx.coroutines.flow.distinctUntilChanged

/** Space between tiles, as a share of a tile. */
private const val TOP_GAP = 0.14f

/** Columns of tiles on one screen. */
private const val TOP_COLUMNS = DualScreenLibrary.TOP_PAGE / DualScreenLibrary.TOP_ROWS

/**
 * The "Library" top screen: the HOME menu's tile grid, made big. Two rows of tiles scroll sideways,
 * store tabs sit in the bar on top (L/R), and the bar along the bottom shows the highlighted game
 * with Details and Play. The bottom screen and the controller move the same highlight.
 */
@Composable
fun DualLibraryTop(modifier: Modifier = Modifier) {
    DualThemeProvider { LibraryTopContent(modifier) }
}

@Composable
private fun LibraryTopContent(modifier: Modifier) {
    val palette = LocalDualPalette.current
    val items by DualScreenLibrary.items.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val openedAppId by DualScreenLibrary.openedAppId.collectAsState()
    val tabLabel by DualScreenLibrary.tabLabel.collectAsState()
    val tabs by DualScreenLibrary.tabs.collectAsState()
    val tabIndex by DualScreenLibrary.tabIndex.collectAsState()
    val installedOnly by DualScreenLibrary.installedOnly.collectAsState()
    val totalCount by DualScreenLibrary.totalCount.collectAsState()
    val playtimes by DualScreenLibrary.steamPlaytimes.collectAsState()
    val options by DualScreenLibrary.optionsTop.collectAsState()
    val games = DualScreenLibrary.games(items)
    val game = games.getOrNull(focusedIndex)

    BoxWithConstraints(modifier.fillMaxSize().dualStripes(palette)) {
        // Laid out for 960×540 and scaled to the screen, like the Game top screen.
        val u = min(maxWidth / 960f, maxHeight / 540f)
        Column(Modifier.fillMaxSize()) {
            DualStatusBar(
                if (installedOnly) "$tabLabel · ${stringResource(R.string.dualdeck_installed_short)}" else tabLabel,
                u,
            )
            TabBar(tabs, tabIndex, tabLabel, u)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val openOptions = options
                when {
                    openOptions != null -> DualOptionsTop(openOptions, games, u)
                    games.isEmpty() -> Text(
                        stringResource(R.string.dualdeck_library_empty),
                        color = palette.muted,
                        fontSize = (u.value * 20).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    else -> TopGrid(games, focusedIndex, openedAppId, u)
                }
            }
            InfoBar(
                game = game,
                subtitle = game?.let {
                    subtitle(it, if (it.gameSource == GameSource.STEAM) playtimes[it.gameId] else null)
                }.orEmpty(),
                position = if (games.isEmpty()) "" else "${focusedIndex + 1} / ${maxOf(totalCount, games.size)}",
                u = u,
            )
        }
    }
}

/** The store tabs, with the L and R shoulder buttons that switch between them. */
@Composable
private fun TabBar(tabs: List<String>, selected: Int, fallback: String, u: Dp) {
    val palette = LocalDualPalette.current
    val listState = rememberLazyListState()
    LaunchedEffect(selected, tabs.size) {
        if (selected in tabs.indices) listState.animateScrollToItem(maxOf(0, selected - 2))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(u * 48)
            .glossyBar(palette)
            .padding(horizontal = u * 12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 10),
    ) {
        ShoulderBadge("L", u) { DualScreenLibrary.actions.onPreviousTab() }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val names = tabs.ifEmpty { listOf(fallback) }
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(u * 6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(names) { index, name ->
                    val on = index == selected || tabs.isEmpty()
                    val shape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .height(u * 32)
                            .clip(shape)
                            .then(
                                if (on) {
                                    Modifier
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep),
                                            ),
                                        )
                                        .gloss(0.6f)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { if (!on) DualScreenLibrary.actions.onSelectTab(index) }
                            .padding(horizontal = u * 16),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            name,
                            color = if (on) Color.White else palette.muted,
                            fontSize = (u.value * 15).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        ShoulderBadge("R", u) { DualScreenLibrary.actions.onNextTab() }
    }
}

/** A round grey button label, like the controller hints on the 3DS. */
@Composable
private fun ShoulderBadge(label: String, u: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(u * 28)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF8D93A0), Color(0xFF5A5D66))))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = (u.value * 14).sp, fontWeight = FontWeight.Black)
    }
}

/** Two rows of big tiles that scroll sideways, keeping the highlight in view. */
@Composable
private fun TopGrid(games: List<LibraryItem>, focusedIndex: Int, openedAppId: String?, u: Dp) {
    val gridState = rememberLazyGridState()
    val blink = rememberBlink()
    val rows = DualScreenLibrary.TOP_ROWS
    KeepInView(gridState, focusedIndex, games.size)
    // Load the next part of the library as the grid nears its end.
    LaunchedEffect(gridState, games.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last ->
                if (DualScreenLibrary.canLoadMore.value && last >= games.size - DualScreenLibrary.TOP_PAGE * 2) {
                    DualScreenLibrary.actions.onLoadMore()
                }
            }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = u * 14)) {
        val side = u * 34
        val tile = min(
            (maxWidth - side * 2) / (TOP_COLUMNS + (TOP_COLUMNS - 1) * TOP_GAP),
            maxHeight / (rows + (rows - 1) * TOP_GAP + 0.1f),
        )
        val gap = tile * TOP_GAP
        LazyHorizontalGrid(
            rows = GridCells.Fixed(rows),
            state = gridState,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            contentPadding = PaddingValues(horizontal = side),
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(tile * rows + gap * (rows - 1) + tile * 0.1f),
        ) {
            items(games.size, key = { games[it].appId }) { index ->
                val game = games[index]
                Box(Modifier.size(tile), contentAlignment = Alignment.BottomCenter) {
                    ChicletTile(
                        game = game,
                        size = tile,
                        highlighted = index == focusedIndex,
                        opened = game.appId == openedAppId,
                        ring = blink,
                        onClick = {
                            // A first tap highlights; a second opens the game's page.
                            val alreadyHighlighted = index == DualScreenLibrary.focusedIndex.value
                            DualScreenLibrary.focusedIndex.value = index
                            if (alreadyHighlighted) {
                                DualScreenLibrary.openRequests.tryEmit(game)
                            } else {
                                DualSounds.nav()
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Scrolls the grid sideways when the highlight leaves the screen. */
@Composable
private fun KeepInView(gridState: LazyGridState, focusedIndex: Int, count: Int) {
    LaunchedEffect(focusedIndex, count) {
        val visible = gridState.layoutInfo.visibleItemsInfo
        if (count == 0 || visible.isEmpty()) return@LaunchedEffect
        val rows = DualScreenLibrary.TOP_ROWS
        val viewportEnd = gridState.layoutInfo.viewportEndOffset
        val fully = visible.filter { it.offset.x >= 0 && it.offset.x + it.size.width <= viewportEnd }
        val first = (fully.minOfOrNull { it.index } ?: visible.first().index) / rows
        val last = (fully.maxOfOrNull { it.index } ?: visible.last().index) / rows
        val column = focusedIndex / rows
        when {
            column < first -> gridState.animateScrollToItem(column * rows)
            column > last -> gridState.animateScrollToItem(maxOf(0, column - TOP_COLUMNS + 1) * rows)
        }
    }
}

/** The highlighted game, with Details and Play, as on the bottom screen's bar. */
@Composable
private fun InfoBar(game: LibraryItem?, subtitle: String, position: String, u: Dp) {
    val palette = LocalDualPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(u * 66)
            .glossyBar(palette, lineOnTop = true)
            .padding(horizontal = u * 14),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 14),
    ) {
        if (game != null) {
            ChicletTile(
                game = game,
                size = u * 54,
                highlighted = false,
                opened = false,
                ring = DualAccents.Accent,
                onClick = { DualScreenLibrary.openRequests.tryEmit(game) },
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                game?.name.orEmpty(),
                color = palette.text,
                fontSize = (u.value * 20).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(subtitle, position).filter { it.isNotEmpty() }.joinToString("  ·  "),
                color = palette.muted,
                fontSize = (u.value * 13).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (game != null) {
            GlossyButton(stringResource(R.string.dualdeck_details), Modifier.width(u * 140)) {
                DualScreenLibrary.openRequests.tryEmit(game)
            }
            if (game.isInstalled) {
                GlossyButton(
                    stringResource(R.string.dualdeck_library_play),
                    Modifier.width(u * 150),
                    color = DualAccents.AccentDeep,
                ) { DualScreenLibrary.actions.onPlay(game) }
            } else {
                GlossyButton(stringResource(R.string.dualdeck_open), Modifier.width(u * 150), color = DualAccents.Accent) {
                    DualScreenLibrary.openRequests.tryEmit(game)
                }
            }
        }
    }
}
