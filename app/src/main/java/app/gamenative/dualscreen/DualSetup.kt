package app.gamenative.dualscreen

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.data.GameSource
import app.gamenative.enums.LoginResult
import app.gamenative.enums.LoginScreen
import app.gamenative.service.SteamService
import app.gamenative.service.amazon.AmazonService
import app.gamenative.service.epic.EpicService
import app.gamenative.service.gog.GOGService
import app.gamenative.service.store.StoreAdapters
import app.gamenative.service.store.StoreGames
import app.gamenative.ui.component.NoExtractOutlinedTextField
import app.gamenative.ui.data.UserLoginState
import app.gamenative.ui.enums.ConnectionState
import app.gamenative.ui.screen.login.QrCodeImage
import app.gamenative.ui.screen.login.dpadFocusEscape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** DualDeck's first-run setup. While it is open, signing in to a store doesn't leave it. */
object DualSetup {
    /** True while the setup is on screen: sign-ins then stay in it instead of opening the library. */
    val active = MutableStateFlow(false)
}

private enum class SetupStep { STORES, STEAM, STORAGE, DONE }

/** A store on the setup's store grid. [signedIn] reads saved sign-ins, so call it off the main thread. */
private class SetupStore(
    val name: String,
    val mark: String,
    val color: Color,
    val signedIn: (Context) -> Boolean,
    val open: () -> Unit,
)

/** What the setup's Steam page needs from the sign-in screen's view model. */
class SetupSteam(
    val connection: ConnectionState,
    val login: UserLoginState,
    val onUsername: (String) -> Unit,
    val onPassword: (String) -> Unit,
    val onRememberSession: (Boolean) -> Unit,
    val onSignIn: () -> Unit,
    val onTwoFactor: (String) -> Unit,
    val onTwoFactorSignIn: () -> Unit,
    val onUseGuardCode: () -> Unit,
    val onQrRetry: () -> Unit,
    val onRetryConnection: () -> Unit,
)

/**
 * The setup, in three steps across both screens, like setting up a new handheld:
 * 1. Stores: a welcome on the top screen, the stores as tiles on the bottom one. Steam signs in on
 *    the top screen (QR code or account name and password, typed with the bottom screen's keyboard);
 *    the other stores open their own sign-in pages.
 * 2. Storage: where new games install.
 * 3. Done: on to the library with [onFinish].
 * Without a second screen, the bottom screen's part sits on the top one.
 */
@Composable
fun DualSetupScreen(
    steam: SetupSteam,
    signIns: Int,
    onLaunchEpic: () -> Unit,
    onLaunchGog: () -> Unit,
    onLaunchAmazon: () -> Unit,
    onLaunchStore: (GameSource) -> Unit,
    onFinish: () -> Unit,
) {
    DisposableEffect(Unit) {
        DualSetup.active.value = true
        onDispose { DualSetup.active.value = false }
    }
    val context = LocalContext.current
    var step by rememberSaveable { mutableStateOf(SetupStep.STORES) }
    var storeCursor by rememberSaveable { mutableIntStateOf(0) }
    var storageCursor by rememberSaveable { mutableIntStateOf(0) }
    val dual by DualScreenLibrary.secondScreenShown.collectAsState()

    val stores = remember {
        buildList {
            add(SetupStore("Steam", "S", Color(0xFF2A475E), { SteamService.isLoggedIn }) { step = SetupStep.STEAM })
            add(SetupStore("Epic", "E", Color(0xFF3A3A3A), { EpicService.hasStoredCredentials(it) }, onLaunchEpic))
            add(SetupStore("GOG", "G", Color(0xFF7A3FD0), { GOGService.hasStoredCredentials(it) }, onLaunchGog))
            add(SetupStore("Amazon", "A", Color(0xFFE8901C), { AmazonService.hasStoredCredentials(it) }, onLaunchAmazon))
            StoreAdapters.all.forEach { adapter ->
                val name = adapter.displayName
                add(
                    SetupStore(
                        name,
                        if (name.length <= 3) name else name.take(1),
                        storeColor(adapter.source),
                        { StoreGames.isSignedIn(it, adapter.source) },
                    ) { onLaunchStore(adapter.source) },
                )
            }
        }
    }
    // Which stores are signed in, checked now and then (and after each sign-in).
    val signedIn by produceState(emptySet<Int>(), signIns, steam.login.loginResult) {
        while (true) {
            value = withContext(Dispatchers.IO) {
                stores.indices.filter { runCatching { stores[it].signedIn(context) }.getOrDefault(false) }.toSet()
            }
            delay(1_500)
        }
    }
    // Steam signed in: back to the stores, ticked.
    LaunchedEffect(steam.login.loginResult, signedIn) {
        val steamIn = steam.login.loginResult == LoginResult.Success || STEAM_INDEX in signedIn
        if (step == SetupStep.STEAM && steamIn) step = SetupStep.STORES
    }

    val storage = rememberStorageChooser()
    val back: () -> Unit = {
        step = when (step) {
            SetupStep.STEAM, SetupStep.STORAGE -> SetupStep.STORES
            SetupStep.DONE -> SetupStep.STORAGE
            SetupStep.STORES -> SetupStep.STORES
        }
    }
    BackHandler(enabled = step != SetupStep.STORES, onBack = back)

    // The controller: the top screen has the key focus, so the bottom screen's tiles and rows are
    // moved through from here. The Steam page uses ordinary focus instead.
    DualKeyHandler(enabled = step != SetupStep.STEAM) { event ->
        val code = event.keyCode
        val handled = when (step) {
            SetupStep.STORES -> when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { storeCursor = (storeCursor - 1).coerceAtLeast(0); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { storeCursor = (storeCursor + 1).coerceAtMost(stores.size - 1); true }
                KeyEvent.KEYCODE_DPAD_UP -> { if (storeCursor >= STORE_COLUMNS) storeCursor -= STORE_COLUMNS; true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { storeCursor = (storeCursor + STORE_COLUMNS).coerceAtMost(stores.size - 1); true }
                else -> null
            }
            SetupStep.STORAGE -> when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> { storageCursor = (storageCursor - 1).coerceAtLeast(0); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { storageCursor = (storageCursor + 1).coerceAtMost(storage.places.size - 1); true }
                else -> null
            }
            else -> null
        }
        if (handled != null) {
            if (event.action == KeyEvent.ACTION_DOWN) DualSounds.nav()
            return@DualKeyHandler true
        }
        val press = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (press) {
                    when (step) {
                        SetupStep.STORES -> stores.getOrNull(storeCursor)?.open?.invoke()
                        SetupStep.STORAGE -> storage.choose(storageCursor)
                        SetupStep.DONE -> onFinish()
                        SetupStep.STEAM -> Unit
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                if (press) {
                    when (step) {
                        SetupStep.STORES -> step = SetupStep.STORAGE
                        SetupStep.STORAGE -> step = SetupStep.DONE
                        SetupStep.DONE -> onFinish()
                        SetupStep.STEAM -> Unit
                    }
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (step == SetupStep.STORES) return@DualKeyHandler false
                if (press) back()
                true
            }
            else -> false
        }
    }

    DualThemeProvider {
        val palette = LocalDualPalette.current
        Column(Modifier.fillMaxSize().dualStripes(palette).statusBarsPadding()) {
            SetupHeader(
                title = when (step) {
                    SetupStep.STORES -> stringResource(R.string.dualdeck_setup_welcome)
                    SetupStep.STEAM -> stringResource(R.string.dualdeck_setup_steam_title)
                    SetupStep.STORAGE -> stringResource(R.string.dualdeck_setup_storage_title)
                    SetupStep.DONE -> stringResource(R.string.dualdeck_setup_done_title)
                },
                step = step,
                steamMark = step == SetupStep.STEAM,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (step) {
                    SetupStep.STORES -> {
                        val pane: @Composable () -> Unit = {
                            StoresPane(stores, signedIn, storeCursor, onPick = { storeCursor = it; stores[it].open() }, onSkip = onFinish) {
                                step = SetupStep.STORAGE
                            }
                        }
                        if (dual) {
                            val names = signedIn.sorted().map { stores[it].name }
                            Intro(
                                art = { AppTile() },
                                headline = stringResource(R.string.dualdeck_setup_stores_title),
                                body = stringResource(R.string.dualdeck_setup_stores_body),
                                extra = if (names.isEmpty()) null else stringResource(R.string.dualdeck_setup_signed_in, names.joinToString(", ")),
                            )
                            BottomScreenContent(pane)
                        } else {
                            pane()
                        }
                    }
                    SetupStep.STEAM -> {
                        SteamSignIn(steam, onBack = back)
                        if (dual) BottomScreenContent { SteamBottom(onBack = back) }
                    }
                    SetupStep.STORAGE -> {
                        val pane: @Composable () -> Unit = {
                            StoragePane(storage, storageCursor, onBack = back) { step = SetupStep.DONE }
                        }
                        if (dual) {
                            Intro(
                                art = { CardArt() },
                                headline = stringResource(R.string.dualdeck_setup_storage_head),
                                body = stringResource(R.string.dualdeck_setup_storage_body),
                            )
                            BottomScreenContent(pane)
                        } else {
                            pane()
                        }
                    }
                    SetupStep.DONE -> {
                        val names = signedIn.sorted().map { stores[it].name }
                        val place = storage.places.getOrNull(storage.current)?.title
                        val summary = listOfNotNull(
                            if (names.isEmpty()) null else stringResource(R.string.dualdeck_setup_signed_in, names.joinToString(", ")),
                            place?.let { stringResource(R.string.dualdeck_setup_installs_to, it) },
                        ).joinToString("\n")
                        val pane: @Composable () -> Unit = { DonePane(onFinish) }
                        if (dual) {
                            Intro(
                                art = { AppTile() },
                                headline = stringResource(R.string.dualdeck_setup_done_head),
                                body = stringResource(R.string.dualdeck_setup_done_body),
                                extra = summary.ifEmpty { null },
                            )
                            BottomScreenContent(pane)
                        } else {
                            pane()
                        }
                    }
                }
            }
        }
    }
}

private const val STORE_COLUMNS = 3

/** Steam is the first store on the grid. */
private const val STEAM_INDEX = 0

private fun storeColor(source: GameSource): Color = when (source.name) {
    "EA" -> Color(0xFFE0384F)
    "UBISOFT" -> Color(0xFF1D6FD6)
    "ROCKSTAR" -> Color(0xFFE5A823)
    else -> Color(0xFF5A5D66)
}

/** The glossy bar along the top: the step's title and the three steps, the current one lit. */
@Composable
private fun SetupHeader(title: String, step: SetupStep, steamMark: Boolean) {
    val palette = LocalDualPalette.current
    Row(
        Modifier.fillMaxWidth().height(60.dp).glossyBar(palette).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (steamMark) {
            Mark("S", Color(0xFF2A475E), 38.dp)
        } else {
            Image(dualLogoPainter(), contentDescription = null, modifier = Modifier.size(36.dp))
        }
        Text(title, color = palette.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val at = when (step) {
            SetupStep.STORES, SetupStep.STEAM -> 0
            SetupStep.STORAGE -> 1
            SetupStep.DONE -> 2
        }
        listOf(R.string.dualdeck_setup_step_stores, R.string.dualdeck_setup_step_storage, R.string.dualdeck_setup_step_done)
            .forEachIndexed { i, res ->
                val (bg, fg) = when {
                    i == at -> Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent)) to Color.White
                    i < at -> Brush.verticalGradient(listOf(Color(0xFFD9F0D9), Color(0xFFC6E8C6))) to Color(0xFF2F7D3A)
                    else -> Brush.verticalGradient(listOf(palette.tileTop, palette.tileBottom)) to palette.muted
                }
                Box(
                    Modifier.height(28.dp).clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (i < at) "✓ ${stringResource(res)}" else "${i + 1} · ${stringResource(res)}",
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
    }
}

/** The top screen of a step: art on the left, a headline and a few words on the right. */
@Composable
private fun Intro(art: @Composable () -> Unit, headline: String, body: String, extra: String? = null) {
    val palette = LocalDualPalette.current
    Row(
        Modifier.fillMaxSize().padding(horizontal = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(44.dp, Alignment.CenterHorizontally),
    ) {
        Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) { art() }
        Column(Modifier.widthIn(max = 480.dp)) {
            Text(headline, color = palette.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp)
            Spacer(Modifier.height(12.dp))
            Text(body, color = palette.muted, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp)
            if (extra != null) {
                Spacer(Modifier.height(18.dp))
                Text(extra, color = DualAccents.Accent, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)
            }
        }
    }
}

/** DualDeck's icon as a big glossy tile. */
@Composable
private fun AppTile() {
    val palette = LocalDualPalette.current
    Box(
        Modifier.size(200.dp).chiclet(palette, RoundedCornerShape(40.dp)).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Color(0xFF111318)),
            contentAlignment = Alignment.Center,
        ) {
            // The light logo, always: the tile is dark in both themes.
            Image(painterResource(R.drawable.dualdeck_splash_icon), contentDescription = null, modifier = Modifier.size(120.dp))
        }
    }
}

/** A memory card, for the storage step. */
@Composable
private fun CardArt() {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 52.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    Box(Modifier.width(166.dp).height(200.dp).chiclet(palette, shape).padding(12.dp)) {
        Column(
            Modifier.fillMaxSize().clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF3B3D47), Color(0xFF15161B)))).padding(top = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { Box(Modifier.width(12.dp).height(30.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFE8C25A))) }
            }
            Spacer(Modifier.weight(1f))
            Text("GAMES", color = DualAccents.AccentGlow, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(30.dp))
        }
    }
}

/** A store's mark: its initial on its color, glossy. */
@Composable
private fun Mark(text: String, color: Color, size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.8f), color)))
            .gloss(0.6f),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** The bottom screen of step 1: a tile per store, ticked once signed in, and Skip / Next. */
@Composable
private fun StoresPane(
    stores: List<SetupStore>,
    signedIn: Set<Int>,
    cursor: Int,
    onPick: (Int) -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxSize().dualStripes(palette)) {
        PaneBar(stringResource(R.string.dualdeck_setup_choose_stores))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp, vertical = 18.dp)) {
            val rows = (stores.size + STORE_COLUMNS - 1) / STORE_COLUMNS
            val gap = 18.dp
            val byWidth = (maxWidth - gap * (STORE_COLUMNS - 1)) / STORE_COLUMNS
            val byHeight = (maxHeight - gap * (rows - 1)) / rows
            val tileHeight = minOf(byHeight, byWidth * 0.8f)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                        for (c in 0 until STORE_COLUMNS) {
                            val i = r * STORE_COLUMNS + c
                            if (i < stores.size) {
                                StoreTile(stores[i], i in signedIn, i == cursor, Modifier.width(byWidth).height(tileHeight)) { onPick(i) }
                            } else {
                                Spacer(Modifier.width(byWidth))
                            }
                        }
                    }
                }
            }
        }
        PaneButtons {
            GlossyButton(stringResource(R.string.dualdeck_setup_skip), Modifier.width(190.dp), onClick = onSkip)
            GlossyButton("${stringResource(R.string.dualdeck_setup_next)}  ▶", Modifier.width(210.dp), color = DualAccents.AccentDeep, onClick = onNext)
        }
    }
}

@Composable
private fun StoreTile(store: SetupStore, signedIn: Boolean, ringed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(18.dp)
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (ringed) Modifier.border(3.dp, DualAccents.AccentLight, RoundedCornerShape(21.dp)) else Modifier)
                .padding(4.dp)
                .chiclet(palette, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .padding(8.dp),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.verticalGradient(listOf(store.color.copy(alpha = 0.8f), store.color)))
                    .gloss(0.6f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(store.mark, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                Text(store.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
        if (signedIn) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3FB45A)),
                contentAlignment = Alignment.Center,
            ) {
                Text("✓", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** The bottom screen of step 2: the places to install to, and Back / Next. */
@Composable
private fun StoragePane(storage: StorageChooser, cursor: Int, onBack: () -> Unit, onNext: () -> Unit) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxSize().dualStripes(palette)) {
        PaneBar(stringResource(R.string.dualdeck_storage_install_to))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 16.dp)) {
            StoragePlaces(storage, cursor = cursor)
            Text(
                stringResource(R.string.dualdeck_setup_storage_later),
                color = palette.muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
            )
        }
        PaneButtons {
            GlossyButton("◀  ${stringResource(R.string.dualdeck_setup_back)}", Modifier.width(190.dp), onClick = onBack)
            GlossyButton("${stringResource(R.string.dualdeck_setup_next)}  ▶", Modifier.width(210.dp), color = DualAccents.AccentDeep, onClick = onNext)
        }
    }
}

/** The bottom screen of step 3: one big button into the library. */
@Composable
private fun DonePane(onFinish: () -> Unit) {
    val palette = LocalDualPalette.current
    Column(
        Modifier.fillMaxSize().dualStripes(palette).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GlossyButton("${stringResource(R.string.dualdeck_setup_start)}  ▶", Modifier.width(300.dp), color = DualAccents.AccentDeep, onClick = onFinish)
    }
}

/** While Steam's page is up top: what to do, and the way back. The keyboard covers this when typing. */
@Composable
private fun SteamBottom(onBack: () -> Unit) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxSize().dualStripes(palette)) {
        PaneBar("Steam")
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Mark("S", Color(0xFF2A475E), 96.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.dualdeck_setup_steam_bottom),
                color = palette.muted,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 24.sp,
            )
        }
        PaneButtons {
            GlossyButton("◀  ${stringResource(R.string.dualdeck_setup_back)}", Modifier.width(210.dp), onClick = onBack)
        }
    }
}

@Composable
private fun PaneBar(title: String) {
    val palette = LocalDualPalette.current
    Box(Modifier.fillMaxWidth().height(44.dp).glossyBar(palette).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
        Text(title, color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun PaneButtons(content: @Composable () -> Unit) {
    val palette = LocalDualPalette.current
    Row(
        Modifier.fillMaxWidth().glossyBar(palette, lineOnTop = true).navigationBarsPadding().height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
    ) { content() }
}

/**
 * Steam's sign-in, all on the top screen: the QR code to scan with the Steam app on the left, the
 * account name and password (or a Steam Guard code) on the right. Typing uses the bottom screen's
 * keyboard. Ordinary focus, so the D-pad moves between the boxes and buttons.
 */
@Composable
private fun SteamSignIn(steam: SetupSteam, onBack: () -> Unit) {
    val palette = LocalDualPalette.current
    val login = steam.login
    Row(
        Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        // The QR code.
        Box(
            Modifier.fillMaxHeight(0.92f).aspectRatio(1f).chiclet(palette, RoundedCornerShape(24.dp)).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val qr = login.qrCode
            when {
                steam.connection == ConnectionState.CONNECTING -> Waiting(stringResource(R.string.dualdeck_setup_steam_connecting))
                steam.connection != ConnectionState.CONNECTED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.dualdeck_setup_steam_offline), color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    SetupButton(stringResource(R.string.dualdeck_setup_retry), onClick = steam.onRetryConnection)
                }
                login.isQrFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.dualdeck_setup_qr_expired), color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    SetupButton(stringResource(R.string.dualdeck_setup_retry), onClick = steam.onQrRetry)
                }
                qr.isNullOrEmpty() -> Waiting(null)
                else -> BoxWithConstraints(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    QrCodeImage(content = qr, size = minOf(maxWidth, maxHeight))
                }
            }
        }
        // The account.
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
            when {
                login.isLoggingIn -> Waiting(stringResource(R.string.dualdeck_setup_steam_signing_in))
                login.loginScreen == LoginScreen.TWO_FACTOR -> SteamGuard(steam, onBack)
                else -> SteamAccount(steam, onBack)
            }
        }
    }
}

@Composable
private fun SteamAccount(steam: SetupSteam, onBack: () -> Unit) {
    val palette = LocalDualPalette.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val signInFocus = remember { FocusRequester() }
    // Start on Sign in, not a box, so the keyboard doesn't pop up before it's wanted.
    LaunchedEffect(Unit) { runCatching { signInFocus.requestFocus() } }

    Text(stringResource(R.string.dualdeck_setup_steam_scan), color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(Modifier.height(6.dp))
    Text(stringResource(R.string.dualdeck_setup_steam_scan_how), color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.dualdeck_setup_steam_or_type), color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    SetupField(
        value = steam.login.username,
        onValue = steam.onUsername,
        label = stringResource(R.string.login_username_hint),
        modifier = Modifier
            .focusRequester(userFocus)
            .dpadFocusEscape(focusManager, keyboard, onDown = { passwordFocus.requestFocus() }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
    )
    Spacer(Modifier.height(10.dp))
    SetupField(
        value = steam.login.password,
        onValue = steam.onPassword,
        label = stringResource(R.string.login_password_hint),
        modifier = Modifier
            .focusRequester(passwordFocus)
            .dpadFocusEscape(focusManager, keyboard, onUp = { userFocus.requestFocus() }, onDown = { signInFocus.requestFocus() }),
        password = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); steam.onSignIn() }),
    )
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SetupCheck(stringResource(R.string.dualdeck_setup_remember), steam.login.rememberSession) { steam.onRememberSession(!steam.login.rememberSession) }
        Spacer(Modifier.weight(1f))
        SetupButton("◀  ${stringResource(R.string.dualdeck_setup_back)}", onClick = onBack)
        SetupButton(
            stringResource(R.string.dualdeck_setup_sign_in),
            accent = true,
            enabled = steam.login.username.isNotBlank() && steam.login.password.isNotBlank() && steam.connection == ConnectionState.CONNECTED,
            modifier = Modifier.focusRequester(signInFocus),
            onClick = steam.onSignIn,
        )
    }
}

/** Steam asks for a code from the Steam app or an email, or to approve the sign-in on a phone. */
@Composable
private fun SteamGuard(steam: SetupSteam, onBack: () -> Unit) {
    val palette = LocalDualPalette.current
    val login = steam.login
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val message = when {
        login.previousCodeIncorrect -> stringResource(R.string.steam_2fa_incorrect)
        login.loginResult == LoginResult.DeviceAuth -> stringResource(R.string.steam_2fa_device)
        login.loginResult == LoginResult.DeviceConfirm -> stringResource(R.string.steam_2fa_confirmation)
        login.loginResult == LoginResult.EmailAuth -> stringResource(R.string.steam_2fa_email, login.email ?: "...")
        else -> ""
    }
    Text(stringResource(R.string.dualdeck_setup_steam_guard), color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(Modifier.height(8.dp))
    Text(message, color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
    Spacer(Modifier.height(16.dp))
    when (login.loginResult) {
        LoginResult.DeviceConfirm -> {
            Waiting(null)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SetupButton("◀  ${stringResource(R.string.dualdeck_setup_back)}", onClick = onBack)
                SetupButton(stringResource(R.string.steam_2fa_use_guard_totp), onClick = steam.onUseGuardCode)
            }
        }
        LoginResult.EmailAuth, LoginResult.DeviceAuth -> {
            val codeFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { codeFocus.requestFocus() } }
            SetupField(
                value = login.twoFactorCode,
                onValue = { steam.onTwoFactor(it.filter(Char::isLetterOrDigit).take(5)) },
                label = stringResource(R.string.two_factor_enter_code),
                modifier = Modifier.focusRequester(codeFocus).dpadFocusEscape(focusManager, keyboard),
                showKeyboardOnFocus = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); if (login.twoFactorCode.length >= 5) steam.onTwoFactorSignIn() }),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SetupButton("◀  ${stringResource(R.string.dualdeck_setup_back)}", onClick = onBack)
                SetupButton(
                    stringResource(R.string.dualdeck_setup_sign_in),
                    accent = true,
                    enabled = login.twoFactorCode.length == 5,
                    onClick = steam.onTwoFactorSignIn,
                )
            }
        }
        else -> Waiting(null)
    }
}

@Composable
private fun Waiting(text: String?) {
    val palette = LocalDualPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        CircularProgressIndicator(color = DualAccents.Accent, modifier = Modifier.size(40.dp))
        if (text != null) {
            Spacer(Modifier.height(12.dp))
            Text(text, color = palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SetupField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    modifier: Modifier,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    password: Boolean = false,
    showKeyboardOnFocus: Boolean = false,
) {
    val palette = LocalDualPalette.current
    NoExtractOutlinedTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        showKeyboardOnFocus = showKeyboardOnFocus,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DualAccents.Accent,
            unfocusedBorderColor = palette.tileBorder,
            focusedContainerColor = palette.tileTop,
            unfocusedContainerColor = palette.tileTop,
            focusedTextColor = palette.text,
            unfocusedTextColor = palette.text,
            focusedLabelColor = DualAccents.Accent,
            unfocusedLabelColor = palette.muted,
            cursorColor = DualAccents.Accent,
        ),
    )
}

/** A glossy pill that shows a ring when the controller is on it. */
@Composable
private fun SetupButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalDualPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .then(if (focused) Modifier.border(3.dp, DualAccents.AccentLight, shape) else Modifier)
            .padding(3.dp)
            .height(44.dp)
            .then(
                if (accent) {
                    Modifier
                        .clip(shape)
                        .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.AccentDeep)))
                        .gloss(0.8f)
                } else {
                    Modifier.chiclet(palette, shape)
                },
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = when {
                !enabled -> (if (accent) Color.White else palette.text).copy(alpha = 0.45f)
                accent -> Color.White
                else -> palette.text
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/** A tick box with its label, ringed when the controller is on it. */
@Composable
private fun SetupCheck(label: String, checked: Boolean, onToggle: () -> Unit) {
    val palette = LocalDualPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (focused) Modifier.border(3.dp, DualAccents.AccentLight, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (checked) DualAccents.Accent else palette.tileTop)
                .border(2.dp, if (checked) DualAccents.AccentDeep else palette.tileBorder, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text("✓", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        }
        Text(label, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
