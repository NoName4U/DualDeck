package app.gamenative.dualscreen

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
import app.gamenative.data.LibraryItem
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import kotlinx.coroutines.flow.distinctUntilChanged

/** Gap between tiles, as a share of a tile's size (the mockup's 18 px at 104 px). */
private const val GAP = 0.17f

/**
 * The bottom screen of the 3DS-style home: a glossy toolbar, the library as glossy "chiclet"
 * tiles with a blinking green ring on the highlighted one, and Details / Play along the bottom.
 */
@Composable
internal fun DualScreenLibraryPane() {
    val palette = LocalDualPalette.current
    val items by DualScreenLibrary.items.collectAsState()
    val totalCount by DualScreenLibrary.totalCount.collectAsState()
    val openedAppId by DualScreenLibrary.openedAppId.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val gridSize by DualScreenLibrary.gridSize.collectAsState()
    val classic by DualScreenLibrary.classicView.collectAsState()
    val canLoadMore by DualScreenLibrary.canLoadMore.collectAsState()
    val installedOnly by DualScreenLibrary.installedOnly.collectAsState()
    val games = DualScreenLibrary.games(items)
    val opened = games.firstOrNull { it.appId == openedAppId }
    val gridState = rememberLazyGridState()
    var popup by remember { mutableStateOf(false) }

    // Keep the highlight on screen as it moves.
    LaunchedEffect(focusedIndex, gridSize, games.size) {
        val visible = gridState.layoutInfo.visibleItemsInfo
        if (games.isEmpty() || visible.isEmpty()) return@LaunchedEffect
        val viewportEnd = gridState.layoutInfo.viewportEndOffset
        val fullyVisible = visible.filter { it.offset.y >= 0 && it.offset.y + it.size.height <= viewportEnd }
        val first = fullyVisible.minOfOrNull { it.index } ?: visible.first().index
        val last = fullyVisible.maxOfOrNull { it.index } ?: visible.last().index
        val columns = gridSize.columns
        when {
            focusedIndex < first -> gridState.animateScrollToItem(focusedIndex / columns * columns)
            focusedIndex > last -> {
                val topRow = (focusedIndex / columns - gridSize.rows + 1).coerceAtLeast(0)
                gridState.animateScrollToItem(topRow * columns)
            }
        }
    }
    // Load the next part of the library when the grid nears its end.
    LaunchedEffect(gridState, games.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last ->
                if (DualScreenLibrary.canLoadMore.value && last >= games.size - gridSize.pageSize * 2) {
                    DualScreenLibrary.actions.onLoadMore()
                }
            }
    }

    Box(Modifier.fillMaxSize().dualStripes(palette)) {
        Column(Modifier.fillMaxSize()) {
            HomeToolbar(gridSize = gridSize, installedOnly = installedOnly, onSun = { popup = true })
            if (games.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        stringResource(if (installedOnly) R.string.dualdeck_none_installed else R.string.dualdeck_library_empty),
                        color = palette.muted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (installedOnly) {
                        GlossyButton(
                            stringResource(R.string.dualdeck_show_all_games),
                            Modifier.width(260.dp),
                            color = DualAccents.Accent,
                        ) { DualScreenLibrary.actions.onToggleInstalled() }
                    }
                }
            } else {
                ChicletGrid(
                    games = games,
                    gridState = gridState,
                    gridSize = gridSize,
                    focusedIndex = focusedIndex,
                    openedAppId = openedAppId,
                    classic = classic,
                    showEmptySlots = !canLoadMore,
                    showAllGamesTile = installedOnly && !canLoadMore,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
            HomeBottomBar(
                opened ?: games.getOrNull(focusedIndex),
                isOpen = opened != null,
                position = stringResource(R.string.dualdeck_position, focusedIndex + 1, maxOf(totalCount, games.size)),
            )
        }
        if (popup) ThemePopup(onClose = { popup = false })
    }
}

// ---------------------------------------------------------------------------------------------
// Toolbar
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeToolbar(gridSize: DualGridSize, installedOnly: Boolean, onSun: () -> Unit) {
    val palette = LocalDualPalette.current
    val context = LocalContext.current
    val actions = DualScreenLibrary.actions
    val sizes = DualGridSize.entries
    Row(
        Modifier.fillMaxWidth().height(50.dp).glossyBar(palette).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ToolIcon(Icons.Filled.WbSunny, palette.icon, R.string.dualdeck_theme, onClick = onSun)
        Spacer(Modifier.width(4.dp))
        // 3DS-style zoom: fewer, bigger tiles or more, smaller ones.
        ToolIcon(
            Icons.Filled.CropSquare,
            if (gridSize.ordinal == 0) DualAccents.Accent else palette.muted,
            R.string.dualdeck_grid_fewer,
        ) { if (gridSize.ordinal > 0) DualScreenLibrary.setGridSize(context, sizes[gridSize.ordinal - 1]) }
        Text(
            gridSize.label,
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 34.dp),
        )
        ToolIcon(
            Icons.Filled.GridView,
            if (gridSize.ordinal == sizes.size - 1) DualAccents.Accent else palette.muted,
            R.string.dualdeck_grid_more,
        ) { if (gridSize.ordinal < sizes.size - 1) DualScreenLibrary.setGridSize(context, sizes[gridSize.ordinal + 1]) }
        // Installed (the default) or every game: always in sight, and X on the controller.
        Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Segmented(
                listOf(stringResource(R.string.dualdeck_installed_short), stringResource(R.string.dualdeck_all_games)),
                selected = if (installedOnly) 0 else 1,
                height = 38.dp,
            ) { if ((it == 0) != installedOnly) DualScreenLibrary.actions.onToggleInstalled() }
        }
        ToolIcon(Icons.Filled.Search, palette.icon, R.string.dualdeck_search) { actions.onSearch() }
        ToolIcon(Icons.Filled.Download, palette.icon, R.string.dualdeck_downloads) { actions.onDownloads() }
        ToolIcon(Icons.Filled.Tune, palette.icon, R.string.dualdeck_filters) { actions.onFilters() }
        ToolIcon(Icons.Filled.Build, palette.icon, R.string.dualdeck_settings) { actions.onSettings() }
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, tint: Color, labelRes: Int, onClick: () -> Unit) {
    val palette = LocalDualPalette.current
    Box(
        Modifier
            .size(38.dp)
            .chiclet(palette, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = stringResource(labelRes), tint = tint, modifier = Modifier.size(22.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Grid
// ---------------------------------------------------------------------------------------------

@Composable
private fun ChicletGrid(
    games: List<LibraryItem>,
    gridState: LazyGridState,
    gridSize: DualGridSize,
    focusedIndex: Int,
    openedAppId: String?,
    classic: Boolean,
    showEmptySlots: Boolean,
    showAllGamesTile: Boolean,
    modifier: Modifier,
) {
    val columns = gridSize.columns
    val rows = gridSize.rows
    val blink = rememberBlink()
    // Like the 3DS, fill the screen and the last row with empty slots.
    // After the installed games, a tile that shows every game.
    val shown = games.size + if (showAllGamesTile) 1 else 0
    val slots = if (showEmptySlots) {
        maxOf(gridSize.pageSize, (shown + columns - 1) / columns * columns)
    } else {
        shown
    }
    BoxWithConstraints(modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        val scrollbar = 14.dp
        val tile = min(
            (maxWidth - scrollbar) / (columns + (columns - 1) * GAP),
            maxHeight / (rows + (rows - 1) * GAP + 0.12f),
        )
        val gap = tile * GAP
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap),
                    contentPadding = PaddingValues(vertical = tile * 0.06f),
                    modifier = Modifier.width(tile * columns + gap * (columns - 1)).fillMaxHeight(),
                ) {
                    items(slots, key = { games.getOrNull(it)?.appId ?: "empty-$it" }) { index ->
                        val game = games.getOrNull(index)
                        if (game == null && showAllGamesTile && index == games.size) {
                            AllGamesTile(tile)
                        } else if (game == null) {
                            EmptySlot(tile)
                        } else {
                            ChicletTile(
                                game = game,
                                size = tile,
                                highlighted = index == focusedIndex,
                                opened = game.appId == openedAppId,
                                ring = blink,
                                onClick = {
                                    val alreadyHighlighted = index == DualScreenLibrary.focusedIndex.value
                                    DualScreenLibrary.focusedIndex.value = index
                                    if (!alreadyHighlighted) DualSounds.nav()
                                    when {
                                        game.appId == openedAppId && game.isInstalled -> DualScreenLibrary.actions.onPlay(game)
                                        // In classic view, or on a second tap, open the game's page.
                                        classic || alreadyHighlighted || openedAppId != null ->
                                            DualScreenLibrary.openRequests.tryEmit(game)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Scrollbar(gridState, columns, rows, slots, Modifier.width(scrollbar).fillMaxHeight())
        }
    }
}

/** A thin 3DS-style scrollbar showing where the screen is in the library. */
@Composable
private fun Scrollbar(gridState: LazyGridState, columns: Int, rows: Int, slots: Int, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val totalRows = maxOf(1, (slots + columns - 1) / columns)
    if (totalRows <= rows) {
        Spacer(modifier)
        return
    }
    val firstRow by remember(columns) { derivedStateOf { gridState.firstVisibleItemIndex / columns } }
    BoxWithConstraints(modifier.padding(vertical = 6.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(50)).background(palette.emptySlot))
        val thumb = maxHeight * (rows.toFloat() / totalRows).coerceIn(0.1f, 1f)
        val top = (maxHeight - thumb) * (firstRow.toFloat() / maxOf(1, totalRows - rows)).coerceIn(0f, 1f)
        Box(
            Modifier
                .offset(y = top)
                .width(8.dp)
                .height(thumb)
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(palette.tileTop, palette.tileBottom)))
                .border(1.dp, palette.tileBorder, RoundedCornerShape(50)),
        )
    }
}

/**
 * A glossy 3DS-style tile: a raised frame around the game's logo over a blurred copy of its
 * art. Without a logo, the banner or the name stands in.
 */
@Composable
private fun ChicletTile(
    game: LibraryItem,
    size: Dp,
    highlighted: Boolean,
    opened: Boolean,
    ring: Color,
    onClick: () -> Unit,
) {
    val palette = LocalDualPalette.current
    val lift by animateFloatAsState(if (highlighted) 1f else 0f, label = "tileLift")
    val backdrop = game.heroImageUrl.ifEmpty { game.capsuleImageUrl }.ifEmpty { game.headerImageUrl }
    val logo = rememberLogo(game)
    val frame = size * 0.9f
    Box(
        Modifier
            .size(size)
            .graphicsLayer { translationY = -3.dp.toPx() * lift }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (highlighted || opened) {
            Box(
                Modifier
                    .size(size)
                    .border(3.5.dp, if (highlighted) ring else DualAccents.Accent, RoundedCornerShape(size * 0.24f)),
            )
        }
        Box(
            Modifier
                .size(frame)
                .chiclet(palette, RoundedCornerShape(size * 0.2f))
                .padding(frame * 0.075f),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(size * 0.13f))
                    .background(Color(0xFF111318))
                    .gloss(),
                contentAlignment = Alignment.Center,
            ) {
                if (backdrop.isNotEmpty()) {
                    SoftArt(backdrop, Modifier.fillMaxSize())
                    Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                }
                if (logo.isNotEmpty()) {
                    LogoImage(logo, game, frame, Modifier.fillMaxSize().padding(frame * 0.08f))
                } else {
                    BannerOrName(game, frame)
                }
                if (!game.isInstalled) {
                    // Dim games that need installing first.
                    Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                }
            }
            if (game.isInstalled) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(DualAccents.Accent)
                        .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                )
            }
        }
    }
}

/** The tile after the installed games: shows every game, installed or not. */
@Composable
private fun AllGamesTile(size: Dp) {
    val palette = LocalDualPalette.current
    Box(Modifier.size(size).clickable { DualScreenLibrary.actions.onToggleInstalled() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .size(size * 0.9f)
                .chiclet(palette, RoundedCornerShape(size * 0.2f))
                .padding(size * 0.06f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(size * 0.04f, Alignment.CenterVertically),
        ) {
            Box(
                Modifier
                    .size(size * 0.34f)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent)))
                    .gloss(0.7f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.GridView, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.2f))
            }
            Text(
                stringResource(R.string.dualdeck_all_games),
                color = palette.text,
                fontSize = (size.value * 0.12f).coerceIn(10f, 16f).sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun EmptySlot(size: Dp) {
    val palette = LocalDualPalette.current
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size * 0.9f)
                .clip(RoundedCornerShape(size * 0.2f))
                .background(palette.emptySlot)
                .border(1.dp, palette.tileBorder.copy(alpha = 0.5f), RoundedCornerShape(size * 0.2f)),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Bottom bar
// ---------------------------------------------------------------------------------------------

/** "Details | Play": the highlighted game's page, and playing it. */
@Composable
private fun HomeBottomBar(game: LibraryItem?, isOpen: Boolean, position: String) {
    val palette = LocalDualPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .glossyBar(palette, lineOnTop = true)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isOpen) {
            GlossyButton(stringResource(R.string.dualdeck_library_back), Modifier.width(150.dp)) {
                DualScreenLibrary.openRequests.tryEmit(null)
            }
        } else {
            GlossyButton(stringResource(R.string.dualdeck_details), Modifier.width(150.dp)) {
                game?.let { DualScreenLibrary.openRequests.tryEmit(it) }
            }
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                game?.name.orEmpty(),
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(position, color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        when {
            game == null -> Spacer(Modifier.width(150.dp))
            game.isInstalled -> GlossyButton(
                stringResource(R.string.dualdeck_library_play),
                Modifier.width(150.dp),
                color = DualAccents.AccentDeep,
            ) { DualScreenLibrary.actions.onPlay(game) }
            isOpen -> Text(
                stringResource(R.string.dualdeck_library_install_on_top),
                color = palette.muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(150.dp),
            )
            else -> GlossyButton(stringResource(R.string.dualdeck_open), Modifier.width(150.dp), color = DualAccents.Accent) {
                DualScreenLibrary.openRequests.tryEmit(game)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Theme popup
// ---------------------------------------------------------------------------------------------

/** The sun button's popup: theme, what the top screen shows, and tile size. */
@Composable
private fun ThemePopup(onClose: () -> Unit) {
    val palette = LocalDualPalette.current
    val context = LocalContext.current
    val theme by DualScreenLibrary.theme.collectAsState()
    val classic by DualScreenLibrary.classicView.collectAsState()
    val gridSize by DualScreenLibrary.gridSize.collectAsState()
    val music by DualMenuMusic.enabled.collectAsState()
    val sounds by DualSounds.enabled.collectAsState()
    val padTyping by DualKeyboard.controllerTyping.collectAsState()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(440.dp)
                .chiclet(palette, RoundedCornerShape(24.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PopupRow(stringResource(R.string.dualdeck_theme)) {
                Segmented(
                    listOf(stringResource(R.string.dualdeck_theme_classic), stringResource(R.string.dualdeck_theme_oled)),
                    selected = if (theme == DualThemeMode.CLASSIC) 0 else 1,
                ) { DualScreenLibrary.setTheme(context, if (it == 0) DualThemeMode.CLASSIC else DualThemeMode.OLED) }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_top_screen)) {
                Segmented(
                    listOf(stringResource(R.string.dualdeck_top_dual), stringResource(R.string.dualdeck_top_classic)),
                    selected = if (classic) 1 else 0,
                ) { DualScreenLibrary.setClassicView(context, it == 1) }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_sounds)) {
                Segmented(
                    listOf(stringResource(R.string.dualdeck_off), stringResource(R.string.dualdeck_on)),
                    selected = if (sounds) 1 else 0,
                ) { DualSounds.setEnabled(context, it == 1) }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_music)) {
                Segmented(
                    listOf(stringResource(R.string.dualdeck_off), stringResource(R.string.dualdeck_on)),
                    selected = if (music) 1 else 0,
                ) { DualMenuMusic.setEnabled(context, it == 1) }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_pad_typing)) {
                Segmented(
                    listOf(stringResource(R.string.dualdeck_off), stringResource(R.string.dualdeck_on)),
                    selected = if (padTyping) 1 else 0,
                ) { DualKeyboard.setControllerTyping(context, it == 1) }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_tile_size)) {
                Segmented(DualGridSize.entries.map { it.label }, selected = gridSize.ordinal) {
                    DualScreenLibrary.setGridSize(context, DualGridSize.entries[it])
                }
            }
            DottedDivider()
            PopupRow(stringResource(R.string.dualdeck_zen_mode)) {
                GlossyButton(stringResource(R.string.dualdeck_zen_start), Modifier.fillMaxWidth().height(42.dp)) {
                    onClose()
                    DualZen.start()
                }
            }
            Spacer(Modifier.height(2.dp))
            GlossyButton(
                stringResource(R.string.dualdeck_ok),
                Modifier.align(Alignment.CenterHorizontally).width(180.dp),
                color = DualAccents.AccentDeep,
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun PopupRow(label: String, content: @Composable () -> Unit) {
    val palette = LocalDualPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            color = palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.width(110.dp),
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

/** A 3DS-style segmented switch: the chosen part lights up green. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, height: Dp = 42.dp, onSelect: (Int) -> Unit) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(palette.inset)
            .border(1.dp, palette.insetBorder, shape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .then(
                        if (on) {
                            Modifier
                                .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                                .gloss(0.6f)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (on) Color.White else palette.muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
    }
}
