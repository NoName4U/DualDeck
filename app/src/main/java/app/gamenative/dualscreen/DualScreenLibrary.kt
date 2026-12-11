package app.gamenative.dualscreen

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.data.GameCompatibilityStatus
import app.gamenative.data.GameSource
import app.gamenative.data.LibraryItem
import app.gamenative.events.AndroidEvent
import coil.ImageLoader
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import com.skydoves.landscapist.coil.LocalCoilImageLoader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** How many tiles a page of the bottom screen shows: columns × rows. */
enum class DualGridSize(val columns: Int, val rows: Int) {
    SMALL(4, 3),
    MEDIUM(5, 3),
    LARGE(6, 4),
    ;

    val pageSize: Int get() = columns * rows
    val label: String get() = "$columns×$rows"
}

/**
 * DualDeck: a 3DS-style library across both screens.
 *
 * With a second display (the Retroid Pocket Duo's bottom screen), the bottom screen shows the
 * library as pages of square tiles and the top screen shows the highlighted game, big. The
 * D-pad moves the highlight, A opens the game's page on the top screen, L2/R2 flip pages and
 * L1/R1 still switch stores. Touch works on the bottom screen: tap a tile to highlight it,
 * tap it again to open it. "Classic view" puts GameNative's own library back on the top screen.
 *
 * The library screen publishes its list and state here, and handles the requests.
 */
object DualScreenLibrary {
    /** Games currently shown in the library (the top screen's tab, filter and sort). */
    val items = MutableStateFlow<List<LibraryItem>>(emptyList())

    /** Number of games in the current tab and filter, including pages not loaded yet. */
    val totalCount = MutableStateFlow(0)

    /** App ID of the game whose page is open on the top screen, or null for the library. */
    val openedAppId = MutableStateFlow<String?>(null)

    /** True while more pages of the library can be loaded. */
    val canLoadMore = MutableStateFlow(false)

    /** Index, in [games], of the highlighted game. */
    val focusedIndex = MutableStateFlow(0)

    /** Tiles per page on the bottom screen. Saved between launches. */
    val gridSize = MutableStateFlow(DualGridSize.SMALL)

    /** True to keep GameNative's own library on the top screen. Saved between launches. */
    val classicView = MutableStateFlow(false)

    /** True while the bottom screen shows the library. */
    val secondScreenShown = MutableStateFlow(false)

    /** True while something on the top screen takes the controller: options, system menu, search. */
    val libraryBusy = MutableStateFlow(false)

    /** Requests from the bottom screen: open this game's page, or null to go back to the library. */
    val openRequests = MutableSharedFlow<LibraryItem?>(extraBufferCapacity = 8)

    /** Set by the library screen while it's shown. */
    internal var actions: DualScreenActions = DualScreenActions()

    /** True when the top screen shows the highlighted game and the controller drives the bottom grid. */
    fun isHomeActive(): Boolean =
        secondScreenShown.value && !classicView.value && openedAppId.value == null && !libraryBusy.value

    fun games(list: List<LibraryItem> = items.value): List<LibraryItem> =
        list.filterNot { it.isRecTeaser || it.isRecLoading || it.recStoreCard }

    fun focusedGame(): LibraryItem? = games().getOrNull(focusedIndex.value)

    internal fun setGridSize(context: Context, size: DualGridSize) {
        gridSize.value = size
        prefs(context).edit().putString(PREF_GRID, size.name).apply()
    }

    internal fun setClassicView(context: Context, classic: Boolean) {
        classicView.value = classic
        prefs(context).edit().putBoolean(PREF_CLASSIC, classic).apply()
    }

    internal fun loadPrefs(context: Context) {
        val p = prefs(context)
        gridSize.value = p.getString(PREF_GRID, null)
            ?.let { name -> DualGridSize.entries.firstOrNull { it.name == name } }
            ?: DualGridSize.SMALL
        classicView.value = p.getBoolean(PREF_CLASSIC, false)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)

    private const val PREF_GRID = "grid_size"
    private const val PREF_CLASSIC = "classic_view"

    /** Moves the highlight like a 3DS home menu: across pages at the left and right edges. */
    internal fun move(dx: Int, dy: Int) {
        val count = games().size
        if (count == 0) return
        val size = gridSize.value
        val i = focusedIndex.value.coerceIn(0, count - 1)
        val page = i / size.pageSize
        val row = (i % size.pageSize) / size.columns
        val col = i % size.columns
        val target = when {
            dx > 0 && col < size.columns - 1 -> i + 1
            dx > 0 -> (page + 1) * size.pageSize + row * size.columns
            dx < 0 && col > 0 -> i - 1
            dx < 0 && page > 0 -> (page - 1) * size.pageSize + row * size.columns + size.columns - 1
            dy > 0 && row < size.rows - 1 -> i + size.columns
            dy < 0 && row > 0 -> i - size.columns
            else -> i
        }
        when {
            target in 0 until count -> focusedIndex.value = target
            // Moving right onto a short last page: land on its last game.
            dx > 0 && (page + 1) * size.pageSize < count -> focusedIndex.value = count - 1
            // Moving down onto a short last row.
            dy > 0 && row < size.rows - 1 && (page * size.pageSize + (row + 1) * size.columns) < count ->
                focusedIndex.value = count - 1
        }
        maybeLoadMore()
    }

    internal fun flipPage(delta: Int) {
        val count = games().size
        if (count == 0) return
        val size = gridSize.value
        val i = focusedIndex.value.coerceIn(0, count - 1)
        val pages = (count + size.pageSize - 1) / size.pageSize
        val page = (i / size.pageSize + delta).coerceIn(0, pages - 1)
        focusedIndex.value = (page * size.pageSize + i % size.pageSize).coerceAtMost(count - 1)
        maybeLoadMore()
    }

    internal fun maybeLoadMore() {
        val count = games().size
        val size = gridSize.value
        if (canLoadMore.value && focusedIndex.value >= count - size.pageSize * 2) actions.onLoadMore()
    }
}

/** What the bottom screen and controller can ask the library screen to do. */
internal class DualScreenActions(
    val onPlay: (LibraryItem) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onDownloads: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onFilters: () -> Unit = {},
    val onSystemMenu: () -> Unit = {},
)

/** Shows [DualScreenLibraryPane] on the first presentation display that isn't the activity's own. */
class DualScreenLibraryController(
    private val activity: ComponentActivity,
    private val imageLoader: ImageLoader,
) {
    private val displayManager = activity.getSystemService(DisplayManager::class.java)
    private var presentation: LibraryPresentation? = null

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = update()
        override fun onDisplayRemoved(displayId: Int) {
            if (presentation?.display?.displayId == displayId) dismiss()
            update()
        }
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    fun start() {
        displayManager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        update()
    }

    fun stop() {
        runCatching { displayManager?.unregisterDisplayListener(listener) }
        dismiss()
    }

    private fun update() {
        val target = findPresentationDisplay()
        if (target == null) {
            dismiss()
            return
        }
        if (presentation?.display?.displayId == target.displayId) return
        dismiss()
        presentation = LibraryPresentation(activity, target, imageLoader).also {
            runCatching { it.show() }
                .onSuccess { DualScreenLibrary.secondScreenShown.value = true }
                .onFailure { presentation = null }
        }
    }

    private fun dismiss() {
        runCatching { presentation?.dismiss() }
        presentation = null
        DualScreenLibrary.secondScreenShown.value = false
    }

    private fun findPresentationDisplay(): Display? {
        val current = activity.display ?: return null
        // Same detection as GameNative's in-game second-screen controls.
        return displayManager
            ?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            ?.firstOrNull { it.displayId != current.displayId && it.name != "HiddenDisplay" }
    }
}

private class LibraryPresentation(
    private val activity: ComponentActivity,
    display: Display,
    private val imageLoader: ImageLoader,
) : Presentation(activity, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Touch only: never take key focus from the top screen, so controller input stays there.
        window?.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(activity)
            decor.setViewTreeViewModelStoreOwner(activity)
            decor.setViewTreeSavedStateRegistryOwner(activity)
        }
        setContentView(
            ComposeView(context).apply {
                setContent {
                    MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
                        CompositionLocalProvider(LocalCoilImageLoader provides imageLoader) {
                            DualScreenLibraryPane()
                        }
                    }
                }
            },
        )
    }
}

private val Background = Color(0xFF0B0D13)
private val Surface = Color(0xFF151923)
private val Border = Color(0xFF2B3140)
private val Accent = Color(0xFF6C63F0)
private val TextPrimary = Color(0xFFF2F4F6)
private val TextMuted = Color(0xFFA3ACB7)

// ---------------------------------------------------------------------------------------------
// Bottom screen
// ---------------------------------------------------------------------------------------------

@Composable
private fun DualScreenLibraryPane() {
    val context = LocalContext.current
    val items by DualScreenLibrary.items.collectAsState()
    val totalCount by DualScreenLibrary.totalCount.collectAsState()
    val openedAppId by DualScreenLibrary.openedAppId.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val gridSize by DualScreenLibrary.gridSize.collectAsState()
    val classic by DualScreenLibrary.classicView.collectAsState()
    val games = DualScreenLibrary.games(items)
    val opened = games.firstOrNull { it.appId == openedAppId }
    val pageCount = maxOf(1, (games.size + gridSize.pageSize - 1) / gridSize.pageSize)
    val pagerState = rememberPagerState { pageCount }

    // Follow the highlight to its page.
    LaunchedEffect(focusedIndex, gridSize, pageCount) {
        val page = (focusedIndex / gridSize.pageSize).coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != page) pagerState.animateScrollToPage(page)
    }
    // A swipe moves the highlight onto the new page, and loads more near the end.
    LaunchedEffect(pagerState, gridSize) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val current = DualScreenLibrary.focusedIndex.value
                if (current / gridSize.pageSize != page) {
                    val count = DualScreenLibrary.games().size
                    if (count > 0) DualScreenLibrary.focusedIndex.value = (page * gridSize.pageSize).coerceAtMost(count - 1)
                }
                DualScreenLibrary.maybeLoadMore()
            }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (opened != null) {
            OpenedGameBar(opened)
        } else {
            Toolbar(
                count = maxOf(totalCount, games.size),
                gridSize = gridSize,
                classic = classic,
                onGridSize = { DualScreenLibrary.setGridSize(context, it) },
                onClassic = { DualScreenLibrary.setClassicView(context, it) },
            )
        }

        if (games.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.dualdeck_library_empty),
                    color = TextMuted,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            HorizontalPager(
                state = pagerState,
                key = { it },
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { page ->
                TilePage(
                    games = games,
                    page = page,
                    gridSize = gridSize,
                    focusedIndex = focusedIndex,
                    openedAppId = openedAppId,
                    classic = classic,
                )
            }
            PageDots(pageCount = pageCount, current = pagerState.currentPage)
        }
    }
}

@Composable
private fun OpenedGameBar(opened: LibraryItem) {
    Row(
        Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = { DualScreenLibrary.openRequests.tryEmit(null) },
            border = BorderStroke(1.dp, Border),
        ) {
            Text(stringResource(R.string.dualdeck_library_back), color = TextPrimary)
        }
        Text(
            opened.name,
            color = TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (opened.isInstalled) {
            Button(
                onClick = { DualScreenLibrary.actions.onPlay(opened) },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 28.dp),
                modifier = Modifier.height(42.dp),
            ) {
                Text(stringResource(R.string.dualdeck_library_play), fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text(stringResource(R.string.dualdeck_library_install_on_top), color = TextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Toolbar(
    count: Int,
    gridSize: DualGridSize,
    classic: Boolean,
    onGridSize: (DualGridSize) -> Unit,
    onClassic: (Boolean) -> Unit,
) {
    val actions = DualScreenLibrary.actions
    Row(
        Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolButton(Icons.Filled.Settings, R.string.dualdeck_settings) { actions.onSettings() }
        ToolButton(Icons.Filled.Download, R.string.dualdeck_downloads) { actions.onDownloads() }
        ToolButton(Icons.Filled.Search, R.string.dualdeck_search) { actions.onSearch() }
        ToolButton(Icons.Filled.FilterList, R.string.dualdeck_filters) { actions.onFilters() }
        Text(
            pluralStringResource(R.plurals.dualdeck_library_count, count, count),
            color = TextMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        // 3DS-style zoom: fewer, bigger tiles or more, smaller ones.
        val sizes = DualGridSize.entries
        ToolButton(Icons.Filled.Remove, R.string.dualdeck_grid_fewer, enabled = gridSize.ordinal > 0) {
            onGridSize(sizes[gridSize.ordinal - 1])
        }
        Text(gridSize.label, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.widthIn(min = 30.dp), textAlign = TextAlign.Center)
        ToolButton(Icons.Filled.Add, R.string.dualdeck_grid_more, enabled = gridSize.ordinal < sizes.size - 1) {
            onGridSize(sizes[gridSize.ordinal + 1])
        }
        ToolButton(
            if (classic) Icons.Filled.ViewQuilt else Icons.Filled.ViewModule,
            if (classic) R.string.dualdeck_dual_view else R.string.dualdeck_classic_view,
            highlighted = classic,
        ) { onClassic(!classic) }
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    labelRes: Int,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (highlighted) Accent.copy(alpha = 0.35f) else Surface),
    ) {
        Icon(
            icon,
            contentDescription = stringResource(labelRes),
            tint = if (enabled) TextPrimary else TextMuted.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun TilePage(
    games: List<LibraryItem>,
    page: Int,
    gridSize: DualGridSize,
    focusedIndex: Int,
    openedAppId: String?,
    classic: Boolean,
) {
    val gap = 8.dp
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val tile = min(
            (maxWidth - gap * (gridSize.columns - 1)) / gridSize.columns,
            (maxHeight - gap * (gridSize.rows - 1)) / gridSize.rows,
        )
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until gridSize.rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in 0 until gridSize.columns) {
                        val index = page * gridSize.pageSize + row * gridSize.columns + col
                        val game = games.getOrNull(index)
                        if (game == null) {
                            // Empty slot, like the 3DS's.
                            Box(
                                Modifier
                                    .size(tile)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Surface.copy(alpha = 0.4f)),
                            )
                        } else {
                            SquareTile(
                                game = game,
                                size = tile,
                                highlighted = index == focusedIndex,
                                opened = game.appId == openedAppId,
                                onClick = {
                                    val alreadyHighlighted = index == DualScreenLibrary.focusedIndex.value
                                    DualScreenLibrary.focusedIndex.value = index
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
        }
    }
}

/**
 * Steam has no square art, so a tile is the game's header banner (which carries the title)
 * over a blurred, zoomed copy of its tall capsule.
 */
@Composable
private fun SquareTile(
    game: LibraryItem,
    size: androidx.compose.ui.unit.Dp,
    highlighted: Boolean,
    opened: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val scale by animateFloatAsState(if (highlighted) 1.06f else 1f, label = "tileScale")
    val capsule = game.capsuleImageUrl
    val header = game.headerImageUrl
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Surface)
            .border(
                width = if (highlighted || opened) 3.dp else 1.dp,
                color = if (highlighted || opened) Accent else Border,
                shape = shape,
            )
            .clickable(onClick = onClick),
    ) {
        // Name underneath, in case the art is missing or still loading.
        Text(
            game.name,
            color = TextMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(6.dp),
        )
        val backdrop = capsule.ifEmpty { header }
        if (backdrop.isNotEmpty()) {
            CoilImage(
                imageModel = { backdrop },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize().blur(14.dp),
            )
            Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
        }
        when {
            header.isNotEmpty() -> CoilImage(
                imageModel = { header },
                imageOptions = ImageOptions(contentScale = ContentScale.Fit),
                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
            )
            capsule.isNotEmpty() -> CoilImage(
                imageModel = { capsule },
                imageOptions = ImageOptions(contentScale = ContentScale.Fit),
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!game.isInstalled) {
            // Dim games that need installing first.
            Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
        } else {
            // Installed: a small dot in the corner.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF4ADE80)),
            )
        }
    }
}

@Composable
private fun PageDots(pageCount: Int, current: Int) {
    Row(
        Modifier.fillMaxWidth().height(12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Too many pages for dots: show "3 / 41" instead.
        if (pageCount > 12) {
            Text("${current + 1} / $pageCount", color = TextMuted, fontSize = 11.sp)
        } else {
            repeat(pageCount) { page ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (page == current) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (page == current) Accent else Border),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Top screen
// ---------------------------------------------------------------------------------------------

/**
 * The top screen of the 3DS-style library: the highlighted game, big. Shown by the library
 * screen in place of its own grid while [DualScreenLibrary.isHomeActive].
 */
@Composable
fun DualScreenHero(modifier: Modifier = Modifier) {
    val items by DualScreenLibrary.items.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val totalCount by DualScreenLibrary.totalCount.collectAsState()
    val games = DualScreenLibrary.games(items)
    val game = games.getOrNull(focusedIndex)

    Box(modifier.fillMaxSize().background(Background)) {
        if (game == null) {
            Text(
                stringResource(R.string.dualdeck_library_empty),
                color = TextMuted,
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
            return@Box
        }
        val art = game.heroImageUrl.ifEmpty { game.headerImageUrl }.ifEmpty { game.capsuleImageUrl }
        if (art.isNotEmpty()) {
            CoilImage(
                imageModel = { art },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Darken towards the bottom-left, where the text sits.
        Spacer(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to Background.copy(alpha = 0.35f),
                    1f to Background.copy(alpha = 0.95f),
                ),
            ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .clickable { DualScreenLibrary.openRequests.tryEmit(game) }
                .padding(start = 40.dp, end = 40.dp, bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (game.logoImageUrl.isNotEmpty()) {
                CoilImage(
                    imageModel = { game.logoImageUrl },
                    imageOptions = ImageOptions(contentScale = ContentScale.Fit, alignment = Alignment.BottomStart),
                    modifier = Modifier.width(420.dp).heightIn(max = 120.dp).height(120.dp),
                )
            } else {
                Text(
                    game.name,
                    color = TextPrimary,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(sourceLabel(game.gameSource))
                if (game.isInstalled) {
                    Chip(stringResource(R.string.dualdeck_installed), Color(0xFF4ADE80))
                } else {
                    Chip(stringResource(R.string.dualdeck_not_installed))
                }
                compatibilityLabel(game.compatibilityStatus)?.let { (text, color) -> Chip(text, color) }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.dualdeck_position, focusedIndex + 1, maxOf(totalCount, games.size)),
                    color = TextMuted,
                    fontSize = 14.sp,
                )
            }
            Text(stringResource(R.string.dualdeck_hero_hints), color = TextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Chip(text: String, color: Color = TextPrimary) {
    Text(
        text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp),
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

// ---------------------------------------------------------------------------------------------
// Host
// ---------------------------------------------------------------------------------------------

/**
 * Call from the library screen. Publishes the library to the second screen, shows the
 * second-screen pane while the library is on screen, routes its requests back, and drives the
 * bottom grid with the controller while [DualScreenLibrary.isHomeActive].
 */
@Composable
fun DualScreenLibraryHost(
    items: List<LibraryItem>,
    totalCount: Int,
    canLoadMore: Boolean,
    selectedAppId: String?,
    busy: Boolean,
    onOpen: (LibraryItem?) -> Unit,
    onPlay: (LibraryItem) -> Unit,
    onLoadMore: () -> Unit,
    onSettings: () -> Unit,
    onDownloads: () -> Unit,
    onSearch: () -> Unit,
    onFilters: () -> Unit,
    onSystemMenu: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = LocalCoilImageLoader.current
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentActions by rememberUpdatedState(
        DualScreenActions(onPlay, onLoadMore, onSettings, onDownloads, onSearch, onFilters, onSystemMenu),
    )

    SideEffect {
        val previous = DualScreenLibrary.games()
        DualScreenLibrary.items.value = items
        DualScreenLibrary.totalCount.value = totalCount
        DualScreenLibrary.canLoadMore.value = canLoadMore
        DualScreenLibrary.openedAppId.value = selectedAppId
        DualScreenLibrary.libraryBusy.value = busy
        DualScreenLibrary.actions = currentActions
        // A new tab, filter or sort starts at the first game; more pages keep the highlight.
        val games = DualScreenLibrary.games()
        if (previous.firstOrNull()?.appId != games.firstOrNull()?.appId) {
            DualScreenLibrary.focusedIndex.value = 0
        } else if (DualScreenLibrary.focusedIndex.value >= games.size) {
            DualScreenLibrary.focusedIndex.value = maxOf(0, games.size - 1)
        }
    }

    LaunchedEffect(Unit) {
        DualScreenLibrary.openRequests.collect { currentOnOpen(it) }
    }

    DisposableEffect(context, imageLoader) {
        DualScreenLibrary.loadPrefs(context)
        val activity = context.findComponentActivity()
        val controller = if (activity != null && imageLoader != null) {
            DualScreenLibraryController(activity, imageLoader).also { it.start() }
        } else {
            null
        }
        val onKey: (AndroidEvent.KeyEvent) -> Boolean = { handleKey(it.event) }
        PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(onKey)
        onDispose {
            PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(onKey)
            controller?.stop()
            DualScreenLibrary.actions = DualScreenActions()
            DualScreenLibrary.openedAppId.value = null
        }
    }
}

/** Controller input for the 3DS-style library. Returns true for keys it used. */
private fun handleKey(event: KeyEvent): Boolean {
    if (!DualScreenLibrary.isHomeActive()) return false
    val down = event.action == KeyEvent.ACTION_DOWN
    val first = down && event.repeatCount == 0
    val actions = DualScreenLibrary.actions
    when (event.keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> if (down) DualScreenLibrary.move(-1, 0)
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) DualScreenLibrary.move(1, 0)
        KeyEvent.KEYCODE_DPAD_UP -> if (down) DualScreenLibrary.move(0, -1)
        KeyEvent.KEYCODE_DPAD_DOWN -> if (down) DualScreenLibrary.move(0, 1)
        KeyEvent.KEYCODE_BUTTON_L2 -> if (first) DualScreenLibrary.flipPage(-1)
        KeyEvent.KEYCODE_BUTTON_R2 -> if (first) DualScreenLibrary.flipPage(1)
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        -> if (first) DualScreenLibrary.focusedGame()?.let { DualScreenLibrary.openRequests.tryEmit(it) }
        KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) actions.onFilters()
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_B,
        -> if (first) actions.onSystemMenu()
        KeyEvent.KEYCODE_BUTTON_Y -> if (first) actions.onSearch()
        else -> return false
    }
    return true
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var ctx: Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is ComponentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
