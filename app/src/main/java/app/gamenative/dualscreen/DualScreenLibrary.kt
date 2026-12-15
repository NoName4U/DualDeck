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

    /** OLED black (default) or the classic cream look. Saved between launches. */
    val theme = MutableStateFlow(DualThemeMode.OLED)

    /** True for the "Library" top screen: a big grid of games instead of the highlighted game. Saved between launches. */
    val classicView = MutableStateFlow(false)

    /** True while the bottom screen shows the library. */
    val secondScreenShown = MutableStateFlow(false)

    /** True while the library shows installed games only (the default). */
    val installedOnly = MutableStateFlow(true)

    /** Name of the library tab shown, such as "Steam". */
    val tabLabel = MutableStateFlow("")

    /** Names of the library tabs, and which one is shown, for the Library top screen's tab bar. */
    val tabs = MutableStateFlow<List<String>>(emptyList())
    val tabIndex = MutableStateFlow(0)

    /** Steam play times by Steam app id, once fetched. */
    val steamPlaytimes = MutableStateFlow<Map<Int, OwnedGames>>(emptyMap())

    /** Steam logo art by Steam app id ("" when the game has none). */
    internal val steamLogos = mutableStateMapOf<Int, String>()

    /** What each loaded logo looks like, by URL. */
    internal val logoLooks = mutableStateMapOf<String, LogoLook>()

    /** True while the library screen is on the top screen. */
    val libraryVisible = MutableStateFlow(false)

    /** Set while the options are open on the bottom screen, for the top screen to show. */
    val optionsTop = MutableStateFlow<DualOptionsTopInfo?>(null)

    /** True while something on the top screen takes the controller: options, system menu, search. */
    val libraryBusy = MutableStateFlow(false)

    /** True while the library is filtered by a search. */
    val searching = MutableStateFlow(false)

    /** True while the search box has the keyboard; the controller then types instead of browsing. */
    val searchTyping = MutableStateFlow(false)

    /** Asks the search box to take the keyboard again. */
    val searchFocusRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Requests from the bottom screen: open this game's page, or null to go back to the library. */
    val openRequests = MutableSharedFlow<LibraryItem?>(extraBufferCapacity = 8)

    /** Set by the library screen while it's shown. */
    internal var actions: DualScreenActions = DualScreenActions()

    /** True when the library is up with no page or menu over it, so the controller moves the highlight. */
    fun isHomeActive(): Boolean =
        secondScreenShown.value && libraryVisible.value && openedAppId.value == null && !libraryBusy.value &&
            !(app.gamenative.utils.UpdateInstaller.shown.value && app.gamenative.utils.UpdateInstaller.isBusy())

    fun games(list: List<LibraryItem> = items.value): List<LibraryItem> = list

    fun focusedGame(): LibraryItem? = games().getOrNull(focusedIndex.value)

    internal fun setGridSize(context: Context, size: DualGridSize) {
        gridSize.value = size
        prefs(context).edit().putString(PREF_GRID, size.name).apply()
    }

    internal fun setClassicView(context: Context, classic: Boolean) {
        classicView.value = classic
        prefs(context).edit().putBoolean(PREF_CLASSIC, classic).apply()
    }

    internal fun setTheme(context: Context, mode: DualThemeMode) {
        theme.value = mode
        prefs(context).edit().putString(PREF_THEME, mode.name).apply()
    }

    internal fun loadPrefs(context: Context) {
        val p = prefs(context)
        gridSize.value = p.getString(PREF_GRID, null)
            ?.let { name -> DualGridSize.entries.firstOrNull { it.name == name } }
            ?: DualGridSize.SMALL
        classicView.value = p.getBoolean(PREF_CLASSIC, false)
        theme.value = p.getString(PREF_THEME, null)
            ?.let { name -> DualThemeMode.entries.firstOrNull { it.name == name } }
            ?: DualThemeMode.OLED
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)

    /** The Library top screen's grid: two rows, six columns to a screen. */
    const val TOP_ROWS = 2
    const val TOP_PAGE = TOP_ROWS * 6

    private const val PREF_GRID = "grid_size"
    private const val PREF_CLASSIC = "classic_view"
    private const val PREF_THEME = "theme"

    /**
     * Moves the highlight. With the Library top screen it follows that screen's grid, which runs in
     * columns of [TOP_ROWS] and scrolls sideways; otherwise the bottom grid, which scrolls up and down.
     */
    internal fun move(dx: Int, dy: Int) {
        val count = games().size
        if (count == 0) return
        if (classicView.value) {
            val i = focusedIndex.value.coerceIn(0, count - 1)
            focusedIndex.value = topGridMove(i, count, dx, dy)
            if (focusedIndex.value != i) DualSounds.nav()
            maybeLoadMore()
            return
        }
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
        if (focusedIndex.value != i) DualSounds.nav()
        maybeLoadMore()
    }

    /** Where a D-pad step goes in the Library top screen's grid: [TOP_ROWS] games to a column. */
    internal fun topGridMove(i: Int, count: Int, dx: Int, dy: Int): Int {
        val row = i % TOP_ROWS
        val target = when {
            dx > 0 -> i + TOP_ROWS
            dx < 0 -> i - TOP_ROWS
            dy > 0 && row < TOP_ROWS - 1 -> i + 1
            dy < 0 && row > 0 -> i - 1
            else -> i
        }
        return when {
            target in 0 until count -> target
            // Right onto a short last column: its last game.
            dx > 0 && (i / TOP_ROWS + 1) * TOP_ROWS < count -> count - 1
            else -> i
        }
    }

    /** Jumps a screenful (L2/R2). */
    internal fun flipPage(delta: Int) {
        val count = games().size
        if (count == 0) return
        val size = gridSize.value
        val i = focusedIndex.value.coerceIn(0, count - 1)
        val (page, step) = if (classicView.value) TOP_PAGE to TOP_ROWS else size.pageSize to size.columns
        focusedIndex.value = (i + delta * page).coerceIn(i % step, count - 1)
        if (focusedIndex.value != i) DualSounds.nav()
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
    val onToggleInstalled: () -> Unit = {},
    val onCloseSearch: () -> Unit = {},
    val onSelectTab: (Int) -> Unit = {},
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
                    MaterialTheme(colorScheme = darkColorScheme(primary = DualColors.Accent)) {
                        CompositionLocalProvider(LocalCoilImageLoader provides imageLoader) {
                            DualThemeProvider {
                                Box(Modifier.fillMaxSize()) {
                                    DualScreenPane(onBack = { activity.onBackPressedDispatcher.onBackPressed() })
                                    DualKeyboardPanel()
                                    DualZen.WindowEffect(window)
                                    DualZen.Overlay(showHint = false)
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Bottom screen
// ---------------------------------------------------------------------------------------------

@Composable
private fun DualScreenPane(onBack: () -> Unit) {
    val libraryVisible by DualScreenLibrary.libraryVisible.collectAsState()
    val custom by DualBottom.content.collectAsState()
    val showing = when {
        custom != null -> "page controls"
        libraryVisible -> "library"
        else -> "away"
    }
    LaunchedEffect(showing) { DualStallWatch.bottom(showing) }
    when {
        custom != null -> custom!!()
        libraryVisible -> DualScreenLibraryPane()
        else -> AwayPane(onBack)
    }
}

/** Shown while the top screen is somewhere other than the library, such as Settings. */
@Composable
private fun AwayPane(onBack: () -> Unit) {
    val palette = LocalDualPalette.current
    Box(Modifier.fillMaxSize().dualStripes(palette)) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        ) {
            Image(
                painter = dualLogoPainter(),
                contentDescription = null,
                modifier = Modifier.size(120.dp),
            )
            GlossyButton(stringResource(R.string.dualdeck_library_back), Modifier.width(220.dp), onClick = onBack)
        }
    }
}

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
    installedOnly: Boolean = false,
    onToggleInstalled: () -> Unit = {},
    searching: Boolean = false,
    onCloseSearch: () -> Unit = {},
    tabs: List<String> = emptyList(),
    tabIndex: Int = 0,
    onSelectTab: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val imageLoader = LocalCoilImageLoader.current
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentActions by rememberUpdatedState(
        DualScreenActions(
            onPlay, onLoadMore, onSettings, onDownloads, onSearch, onFilters, onSystemMenu, onPreviousTab, onNextTab,
            onToggleInstalled, onCloseSearch, onSelectTab,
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
        DualScreenLibrary.tabs.value = tabs
        DualScreenLibrary.tabIndex.value = tabIndex
        DualScreenLibrary.installedOnly.value = installedOnly
        DualScreenLibrary.searching.value = searching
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
        DualStallWatch.top("library")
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
        DualSounds.init(context)
        DualKeyboard.init(context)
        DualStallWatch.start()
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
    if (!DualScreenLibrary.isHomeActive() || DualScreenLibrary.searchTyping.value) return false
    val searching = DualScreenLibrary.searching.value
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
        KeyEvent.KEYCODE_BUTTON_START -> if (first) actions.onSystemMenu()
        KeyEvent.KEYCODE_BUTTON_B -> if (first) {
            if (searching) actions.onCloseSearch() else actions.onSystemMenu()
        }
        KeyEvent.KEYCODE_BUTTON_Y -> if (first) {
            if (searching) DualScreenLibrary.searchFocusRequests.tryEmit(Unit) else actions.onSearch()
        }
        KeyEvent.KEYCODE_BUTTON_X -> if (first) actions.onToggleInstalled()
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
