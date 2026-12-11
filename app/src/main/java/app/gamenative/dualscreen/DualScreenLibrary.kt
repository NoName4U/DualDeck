package app.gamenative.dualscreen

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.text.format.DateUtils
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import app.gamenative.data.OwnedGames
import app.gamenative.service.SteamService
import app.gamenative.events.AndroidEvent
import coil.ImageLoader
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import com.skydoves.landscapist.coil.CoilImageState
import com.skydoves.landscapist.coil.LocalCoilImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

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

    /** Name of the library tab shown, such as "Steam". */
    val tabLabel = MutableStateFlow("")

    /** Steam play times by Steam app id, once fetched. */
    val steamPlaytimes = MutableStateFlow<Map<Int, OwnedGames>>(emptyMap())

    /** Steam logo art by Steam app id ("" when the game has none). */
    internal val steamLogos = mutableStateMapOf<Int, String>()

    /** What each loaded logo looks like, by URL. */
    internal val logoLooks = mutableStateMapOf<String, LogoLook>()

    /** True while the library screen is on the top screen. */
    val libraryVisible = MutableStateFlow(false)

    /** True while something on the top screen takes the controller: options, system menu, search. */
    val libraryBusy = MutableStateFlow(false)

    /** Requests from the bottom screen: open this game's page, or null to go back to the library. */
    val openRequests = MutableSharedFlow<LibraryItem?>(extraBufferCapacity = 8)

    /** Set by the library screen while it's shown. */
    internal var actions: DualScreenActions = DualScreenActions()

    /** True when the top screen shows the highlighted game and the controller drives the bottom grid. */
    fun isHomeActive(): Boolean =
        secondScreenShown.value && libraryVisible.value && !classicView.value && openedAppId.value == null && !libraryBusy.value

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

    /** Moves the highlight through the grid, which scrolls up and down. */
    internal fun move(dx: Int, dy: Int) {
        val count = games().size
        if (count == 0) return
        val columns = gridSize.value.columns
        val i = focusedIndex.value.coerceIn(0, count - 1)
        val col = i % columns
        val target = when {
            dx > 0 && col < columns - 1 -> i + 1
            dx < 0 && col > 0 -> i - 1
            dy > 0 -> i + columns
            dy < 0 -> i - columns
            else -> i
        }
        when {
            target in 0 until count -> focusedIndex.value = target
            // Down onto a short last row: its last game.
            dy > 0 && (i / columns + 1) * columns < count -> focusedIndex.value = count - 1
        }
        maybeLoadMore()
    }

    /** Jumps a screenful up or down (L2/R2). */
    internal fun flipPage(delta: Int) {
        val count = games().size
        if (count == 0) return
        val size = gridSize.value
        val i = focusedIndex.value.coerceIn(0, count - 1)
        focusedIndex.value = (i + delta * size.pageSize).coerceIn(i % size.columns, count - 1)
        maybeLoadMore()
    }

    internal fun maybeLoadMore() {
        val count = games().size
        val size = gridSize.value
        if (canLoadMore.value && focusedIndex.value >= count - size.pageSize * 2) actions.onLoadMore()
    }
}

internal enum class LogoLook { NORMAL, DARK, EMPTY }

/** What the bottom screen and controller can ask the library screen to do. */
internal class DualScreenActions(
    val onPlay: (LibraryItem) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onDownloads: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onFilters: () -> Unit = {},
    val onSystemMenu: () -> Unit = {},
    val onPreviousTab: () -> Unit = {},
    val onNextTab: () -> Unit = {},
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
                            DualScreenPane(onBack = { activity.onBackPressedDispatcher.onBackPressed() })
                        }
                    }
                }
            },
        )
    }
}

private val Background = Color(0xFF000000)
private val Surface = Color(0xFF111318)
private val Border = Color(0xFF2B3140)
private val Accent = Color(0xFF6C63F0)
private val TextPrimary = Color(0xFFF2F4F6)
private val TextMuted = Color(0xFFA3ACB7)
private val HeroBackground = Color(0xFF000000)

// ---------------------------------------------------------------------------------------------
// Bottom screen
// ---------------------------------------------------------------------------------------------

@Composable
private fun DualScreenPane(onBack: () -> Unit) {
    val libraryVisible by DualScreenLibrary.libraryVisible.collectAsState()
    val custom by DualBottom.content.collectAsState()
    when {
        custom != null -> custom!!()
        libraryVisible -> DualScreenLibraryPane()
        else -> AwayPane(onBack)
    }
}

/** Shown while the top screen is somewhere other than the library, such as Settings. */
@Composable
private fun AwayPane(onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Background).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        Image(
            painter = painterResource(R.drawable.dualdeck_splash_icon),
            contentDescription = null,
            modifier = Modifier.size(120.dp),
        )
        OutlinedButton(
            onClick = onBack,
            border = BorderStroke(1.dp, Border),
            contentPadding = PaddingValues(horizontal = 32.dp),
            modifier = Modifier.height(52.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = TextPrimary)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.dualdeck_library_back), color = TextPrimary, fontSize = 17.sp)
        }
    }
}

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
    val gridState = rememberLazyGridState()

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

    Column(
        Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (opened != null) {
            OpenedGameBar()
        } else {
            Toolbar(
                position = focusedIndex + 1,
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
            TileGrid(
                games = games,
                gridState = gridState,
                gridSize = gridSize,
                focusedIndex = focusedIndex,
                openedAppId = openedAppId,
                classic = classic,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
        (opened ?: games.getOrNull(focusedIndex))?.let { GameFooter(it, isOpen = opened != null) }
    }
}

/** The highlighted (or open) game's name, with Play, as in the mockup. */
@Composable
private fun GameFooter(game: LibraryItem, isOpen: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            game.name,
            color = TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        when {
            game.isInstalled -> Button(
                onClick = { DualScreenLibrary.actions.onPlay(game) },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 28.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Text(stringResource(R.string.dualdeck_library_play), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            isOpen -> Text(stringResource(R.string.dualdeck_library_install_on_top), color = TextMuted, fontSize = 13.sp)
            else -> OutlinedButton(
                onClick = { DualScreenLibrary.openRequests.tryEmit(game) },
                border = BorderStroke(1.dp, Border),
                modifier = Modifier.height(44.dp),
            ) {
                Text(stringResource(R.string.dualdeck_open), color = TextPrimary, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun OpenedGameBar() {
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
    }
}

@Composable
private fun Toolbar(
    position: Int,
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
            stringResource(R.string.dualdeck_position, position, count),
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

/** The library as square tiles, [DualGridSize.columns] across, scrolling up and down. */
@Composable
private fun TileGrid(
    games: List<LibraryItem>,
    gridState: LazyGridState,
    gridSize: DualGridSize,
    focusedIndex: Int,
    openedAppId: String?,
    classic: Boolean,
    modifier: Modifier,
) {
    val gap = 8.dp
    val lift = 6.dp
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        // Size tiles so [DualGridSize.rows] rows fill the screen's height.
        val tile = min(
            (maxWidth - gap * (gridSize.columns - 1)) / gridSize.columns,
            (maxHeight - lift * 2 - gap * (gridSize.rows - 1)) / gridSize.rows,
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridSize.columns),
            state = gridState,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            contentPadding = PaddingValues(vertical = lift),
            modifier = Modifier.width(tile * gridSize.columns + gap * (gridSize.columns - 1)).fillMaxHeight(),
        ) {
            itemsIndexed(games, key = { _, it -> it.appId }) { index, game ->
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

/**
 * Steam has no square art, so a tile is the game's logo over a blurred copy of its artwork.
 * Without a logo, the name stands in.
 */
@Composable
private fun SquareTile(
    game: LibraryItem,
    size: Dp,
    highlighted: Boolean,
    opened: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val lift by animateFloatAsState(if (highlighted) 1f else 0f, label = "tileLift")
    val backdrop = game.heroImageUrl.ifEmpty { game.capsuleImageUrl }.ifEmpty { game.headerImageUrl }
    val logo = rememberLogo(game)
    Box(
        Modifier
            .size(size)
            .graphicsLayer { translationY = -3.dp.toPx() * lift }
            // The mockup's ring: a gap, then the accent.
            .border(if (highlighted || opened) 3.dp else 0.dp, if (highlighted || opened) Accent else Color.Transparent, RoundedCornerShape(19.dp))
            .padding(if (highlighted || opened) 5.dp else 0.dp)
            .clip(shape)
            .background(Surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (backdrop.isNotEmpty()) {
            CoilImage(
                imageModel = { backdrop },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }.blur(18.dp),
            )
            Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
        }
        if (logo.isNotEmpty()) {
            LogoImage(logo, game, size, Modifier.fillMaxSize().padding(size * 0.1f))
        } else {
            BannerOrName(game, size)
        }
        if (!game.isInstalled) {
            // Dim games that need installing first.
            Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        } else {
            // Installed: a small dot in the corner.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF4ADE80)),
            )
        }
    }
}

@Composable
private fun TileName(name: String, size: Dp) {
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
private fun LogoImage(url: String, game: LibraryItem, size: Dp, modifier: Modifier) {
    val look = DualScreenLibrary.logoLooks[url]
    if (look == LogoLook.EMPTY) {
        // Some games' Steam logo is a blank placeholder, with the logo painted into their art
        // instead. Their banner carries the logo, so show that.
        BannerOrName(game, size)
        return
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (look == LogoLook.DARK) {
            CoilImage(
                imageModel = { url },
                imageOptions = ImageOptions(
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.White),
                    alpha = 0.85f,
                ),
                modifier = Modifier.fillMaxSize().blur(6.dp, BlurredEdgeTreatment.Unbounded),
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
private fun BannerOrName(game: LibraryItem, size: Dp) {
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
private fun lookOf(drawable: Drawable?): LogoLook {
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
private fun rememberLogo(game: LibraryItem): String {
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

// ---------------------------------------------------------------------------------------------
// Top screen
// ---------------------------------------------------------------------------------------------

/**
 * The top screen of the 3DS-style library, as in the DualDeck mockup: the highlighted game's
 * cover beside its name, compatibility, last played and play time. Shown by the library screen
 * in place of its own grid while [DualScreenLibrary.isHomeActive].
 */
@Composable
fun DualScreenHero(modifier: Modifier = Modifier) {
    val items by DualScreenLibrary.items.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val totalCount by DualScreenLibrary.totalCount.collectAsState()
    val tabLabel by DualScreenLibrary.tabLabel.collectAsState()
    val playtimes by DualScreenLibrary.steamPlaytimes.collectAsState()
    val games = DualScreenLibrary.games(items)
    val game = games.getOrNull(focusedIndex)
    val count = maxOf(totalCount, games.size)

    BoxWithConstraints(modifier.fillMaxSize().background(HeroBackground)) {
        // Scale the mockup's 960×540 layout to the screen.
        val u = min(maxWidth / 960f, maxHeight / 540f)
        Column(Modifier.fillMaxSize()) {
            // Header: the tab (tap the arrows or use L1/R1) and the game count.
            Row(
                Modifier.fillMaxWidth().height(u * 56).padding(horizontal = u * 24),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderArrow(left = true, u = u) { DualScreenLibrary.actions.onPreviousTab() }
                Text(
                    tabLabel.ifEmpty { stringResource(R.string.dualdeck_library_title) },
                    color = TextMuted,
                    fontSize = (u.value * 16).sp,
                    fontWeight = FontWeight.Medium,
                )
                HeaderArrow(left = false, u = u) { DualScreenLibrary.actions.onNextTab() }
                Spacer(Modifier.weight(1f))
                Text(
                    pluralStringResource(R.plurals.dualdeck_library_count, count, count),
                    color = TextMuted,
                    fontSize = (u.value * 16).sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (game == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.dualdeck_library_empty),
                        color = TextMuted,
                        fontSize = (u.value * 18).sp,
                        textAlign = TextAlign.Center,
                    )
                }
                return@Column
            }
            Row(
                Modifier
                    .fillMaxSize()
                    .clickable { DualScreenLibrary.openRequests.tryEmit(game) }
                    .padding(start = u * 48, end = u * 48, bottom = u * 40, top = u * 8),
                horizontalArrangement = Arrangement.spacedBy(u * 44),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverCard(game, Modifier.width(u * 280).height(u * 400))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 20)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 8)) {
                        compatibilityLabel(game.compatibilityStatus)?.let { (text, color) -> Chip(text, color, u) }
                        if (game.isInstalled) {
                            Chip(stringResource(R.string.dualdeck_installed), Color(0xFF86DCCF), u)
                        } else {
                            Chip(stringResource(R.string.dualdeck_not_installed), TextMuted, u)
                        }
                        Chip(sourceLabel(game.gameSource), TextMuted, u)
                    }
                    Text(
                        game.name,
                        color = TextPrimary,
                        fontSize = (u.value * 46).sp,
                        lineHeight = (u.value * 48).sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val owned = if (game.gameSource == GameSource.STEAM) playtimes[game.gameId] else null
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 24)) {
                        Stat(
                            stringResource(R.string.dualdeck_last_played),
                            lastPlayedText(owned?.rtimeLastPlayed ?: 0),
                            u,
                            Modifier.weight(1f),
                        )
                        Stat(
                            stringResource(R.string.dualdeck_play_time),
                            playTimeText(owned?.playtimeForever ?: 0),
                            u,
                            Modifier.weight(1f),
                        )
                    }
                    Text(
                        stringResource(if (game.isInstalled) R.string.dualdeck_hint_play else R.string.dualdeck_hint_install),
                        color = TextMuted,
                        fontSize = (u.value * 15).sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderArrow(left: Boolean, u: Dp, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(u * 40)) {
        Icon(
            if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(u * 26),
        )
    }
}

/** The tall cover, or the logo over blurred art when there's no cover. */
@Composable
private fun CoverCard(game: LibraryItem, modifier: Modifier) {
    val logo = rememberLogo(game)
    Box(
        modifier
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Surface),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            game.name,
            color = TextMuted,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp),
        )
        if (game.capsuleImageUrl.isNotEmpty()) {
            CoilImage(
                imageModel = { game.capsuleImageUrl },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val art = game.heroImageUrl.ifEmpty { game.headerImageUrl }
            if (art.isNotEmpty()) {
                CoilImage(
                    imageModel = { art },
                    imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                    modifier = Modifier.fillMaxSize().blur(18.dp),
                )
            }
            if (logo.isNotEmpty()) {
                CoilImage(
                    imageModel = { logo },
                    imageOptions = ImageOptions(contentScale = ContentScale.Fit),
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, u: Dp, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u * 4)) {
        Text(label, color = TextMuted, fontSize = (u.value * 13).sp)
        Text(value, color = TextPrimary, fontSize = (u.value * 20).sp, fontWeight = FontWeight.SemiBold)
    }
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
    tabLabel: String,
    onPreviousTab: () -> Unit,
    onNextTab: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = LocalCoilImageLoader.current
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentActions by rememberUpdatedState(
        DualScreenActions(
            onPlay, onLoadMore, onSettings, onDownloads, onSearch, onFilters, onSystemMenu, onPreviousTab, onNextTab,
        ),
    )

    SideEffect {
        val previous = DualScreenLibrary.games()
        DualScreenLibrary.items.value = items
        DualScreenLibrary.totalCount.value = totalCount
        DualScreenLibrary.canLoadMore.value = canLoadMore
        DualScreenLibrary.openedAppId.value = selectedAppId
        DualScreenLibrary.libraryBusy.value = busy
        DualScreenLibrary.tabLabel.value = tabLabel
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

    // Steam play times and last-played dates for the top screen.
    LaunchedEffect(Unit) {
        if (DualScreenLibrary.steamPlaytimes.value.isNotEmpty()) return@LaunchedEffect
        val steamId = SteamService.userSteamId?.convertToUInt64() ?: return@LaunchedEffect
        runCatching { SteamService.getOwnedGames(steamId) }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { games -> DualScreenLibrary.steamPlaytimes.value = games.associateBy { it.appId } }
    }

    DisposableEffect(Unit) {
        DualScreenLibrary.libraryVisible.value = true
        val onKey: (AndroidEvent.KeyEvent) -> Boolean = { handleKey(it.event) }
        PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(onKey)
        onDispose {
            PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(onKey)
            DualScreenLibrary.libraryVisible.value = false
            DualScreenLibrary.actions = DualScreenActions()
            DualScreenLibrary.openedAppId.value = null
        }
    }
}

/**
 * Call once from the app's main screen. Keeps the bottom screen showing DualDeck while [enabled]
 * (everywhere but in a game, where GameNative's own second-screen controls take over): the
 * library while it's open, else a way back to it.
 */
@Composable
fun DualScreenPresenter(enabled: Boolean) {
    val context = LocalContext.current
    val imageLoader = LocalCoilImageLoader.current
    DisposableEffect(context, imageLoader, enabled) {
        DualScreenLibrary.loadPrefs(context)
        val activity = context.findComponentActivity()
        val controller = if (enabled && activity != null && imageLoader != null) {
            DualScreenLibraryController(activity, imageLoader).also { it.start() }
        } else {
            null
        }
        onDispose { controller?.stop() }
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
