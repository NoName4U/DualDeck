package app.gamenative.dualscreen

import android.app.Presentation
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.gamenative.R
import app.gamenative.data.LibraryItem
import coil.ImageLoader
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import com.skydoves.landscapist.coil.LocalCoilImageLoader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * DualDeck: the library on a second screen.
 *
 * While the library is open and the device has a second display (the Retroid Pocket Duo's
 * bottom screen), that display shows a touch grid of the library. Tapping a game opens its
 * page on the top screen; tapping it again, or Play, starts it. The top screen keeps
 * GameNative's own library and game pages, so controllers work there as before.
 *
 * The library screen publishes its list and selection here, and handles open/play requests.
 */
object DualScreenLibrary {
    /** Games currently shown in the library (the top screen's tab, filter and sort). */
    val items = MutableStateFlow<List<LibraryItem>>(emptyList())

    /** App ID of the game whose page is open on the top screen, or null for the library. */
    val openedAppId = MutableStateFlow<String?>(null)

    /** True while more pages of the library can be loaded. */
    val canLoadMore = MutableStateFlow(false)

    /** Requests from the bottom screen: open this game's page, or null to go back to the library. */
    val openRequests = MutableSharedFlow<LibraryItem?>(extraBufferCapacity = 8)

    /** Set by the library screen while it's shown. */
    internal var onPlay: (LibraryItem) -> Unit = {}
    internal var onLoadMore: () -> Unit = {}
}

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
            runCatching { it.show() }.onFailure { presentation = null }
        }
    }

    private fun dismiss() {
        runCatching { presentation?.dismiss() }
        presentation = null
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

@Composable
private fun DualScreenLibraryPane() {
    val items by DualScreenLibrary.items.collectAsState()
    val openedAppId by DualScreenLibrary.openedAppId.collectAsState()
    val canLoadMore by DualScreenLibrary.canLoadMore.collectAsState()
    val games = items.filterNot { it.isRecTeaser || it.isRecLoading || it.recStoreCard }
    val opened = games.firstOrNull { it.appId == openedAppId }
    val gridState = rememberLazyGridState()

    // Load the next page when the grid nears its end.
    LaunchedEffect(gridState, games.size, canLoadMore) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .filter { canLoadMore && games.isNotEmpty() && it >= games.size - 6 }
            .collect { DualScreenLibrary.onLoadMore() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: the open game with Play and Back, or the library title.
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (opened != null) {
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
                        onClick = { DualScreenLibrary.onPlay(opened) },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 28.dp),
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(stringResource(R.string.dualdeck_library_play), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text(
                        stringResource(R.string.dualdeck_library_install_on_top),
                        color = TextMuted,
                        fontSize = 13.sp,
                    )
                }
            } else {
                Text(
                    stringResource(R.string.dualdeck_library_title),
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    pluralCount(games.size),
                    color = TextMuted,
                    fontSize = 13.sp,
                )
            }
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
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                itemsIndexed(games, key = { _, it -> it.appId }) { _, game ->
                    GameTile(
                        game = game,
                        selected = game.appId == openedAppId,
                        onClick = {
                            if (game.appId == openedAppId && game.isInstalled) {
                                DualScreenLibrary.onPlay(game)
                            } else {
                                DualScreenLibrary.openRequests.tryEmit(game)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun pluralCount(count: Int): String =
    androidx.compose.ui.res.pluralStringResource(R.plurals.dualdeck_library_count, count, count)

@Composable
private fun GameTile(game: LibraryItem, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(Surface)
            .border(if (selected) 3.dp else 1.dp, if (selected) Accent else Border, shape)
            .clickable(onClick = onClick),
    ) {
        // Name underneath, in case the art is missing or still loading.
        Text(
            game.name,
            color = TextMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(8.dp),
        )
        val art = game.capsuleImageUrl.ifEmpty { game.headerImageUrl }
        if (art.isNotEmpty()) {
            CoilImage(
                imageModel = { art },
                imageOptions = ImageOptions(contentScale = ContentScale.Crop),
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!game.isInstalled) {
            // Dim games that need installing first.
            Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
    }
}

/**
 * Call from the library screen. Publishes the library to the second screen, shows the
 * second-screen pane while the library is on screen, and routes its requests back.
 */
@Composable
fun DualScreenLibraryHost(
    items: List<LibraryItem>,
    canLoadMore: Boolean,
    selectedAppId: String?,
    onOpen: (LibraryItem?) -> Unit,
    onPlay: (LibraryItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val imageLoader = LocalCoilImageLoader.current
    val currentOnOpen by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val currentOnPlay by androidx.compose.runtime.rememberUpdatedState(onPlay)
    val currentOnLoadMore by androidx.compose.runtime.rememberUpdatedState(onLoadMore)

    androidx.compose.runtime.SideEffect {
        DualScreenLibrary.items.value = items
        DualScreenLibrary.canLoadMore.value = canLoadMore
        DualScreenLibrary.openedAppId.value = selectedAppId
    }

    LaunchedEffect(Unit) {
        DualScreenLibrary.openRequests.collect { currentOnOpen(it) }
    }

    androidx.compose.runtime.DisposableEffect(context, imageLoader) {
        DualScreenLibrary.onPlay = { currentOnPlay(it) }
        DualScreenLibrary.onLoadMore = { currentOnLoadMore() }
        val activity = context.findComponentActivity()
        val controller = if (activity != null && imageLoader != null) {
            DualScreenLibraryController(activity, imageLoader).also { it.start() }
        } else {
            null
        }
        onDispose {
            controller?.stop()
            DualScreenLibrary.onPlay = {}
            DualScreenLibrary.onLoadMore = {}
            DualScreenLibrary.openedAppId.value = null
        }
    }
}

private fun android.content.Context.findComponentActivity(): ComponentActivity? {
    var ctx: android.content.Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is ComponentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
