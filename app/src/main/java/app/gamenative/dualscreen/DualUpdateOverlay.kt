package app.gamenative.dualscreen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.utils.UpdateInstaller
import app.gamenative.utils.UpdateInstaller.State

/**
 * DualDeck's update screen: the download scene with DualDeck's logo filling up. Hide leaves it
 * running in the background with a progress chip in the status bar, which brings it back.
 */
@Composable
fun DualUpdateOverlay() {
    val state by UpdateInstaller.state.collectAsState()
    val shown by UpdateInstaller.shown.collectAsState()
    val version by UpdateInstaller.versionName.collectAsState()
    if (state == State.Idle) return

    // A problem needs an answer, so it comes back even if hidden.
    LaunchedEffect(state) {
        if (state is State.Failed || state == State.NeedsPermission) UpdateInstaller.shown.value = true
        // Downloaded: the finishing chime.
        if (state == State.Installing) DualSounds.done()
    }

    DualThemeProvider {
        // Hidden, it shows as a chip in the top screen's status bar (see DualUpdateChip)
        // and as a panel on the Downloads page (see DualUpdateShowcase).
        if (shown) UpdateScreen(state, version)
    }
}

@Composable
private fun UpdateScreen(state: State, version: String) {
    val context = LocalContext.current
    val palette = LocalDualPalette.current
    BackHandler { UpdateInstaller.close() }

    // Back from Android's settings with installs now allowed: carry on without a tap.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) UpdateInstaller.retryIfAllowed(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val (progress, title, detail) = updateTexts(state, version)

    Column(
        Modifier
            .fillMaxSize()
            // Taps stay on this screen.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        DualDownloadScene(
            progress = progress,
            running = state is State.Downloading,
            title = title,
            detail = detail,
            modifier = Modifier.weight(1f),
        ) {
            Image(dualLogoPainter(), contentDescription = null, modifier = Modifier.fillMaxSize().padding(10.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .glossyBar(palette, lineOnTop = true)
                .navigationBarsPadding()
                .height(60.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            when (state) {
                is State.Downloading, State.Installing ->
                    GlossyButton(stringResource(R.string.dualdeck_update_hide), Modifier.width(180.dp)) {
                        UpdateInstaller.close()
                    }
                State.NeedsPermission -> {
                    GlossyButton(stringResource(R.string.dualdeck_update_close), Modifier.width(150.dp)) {
                        UpdateInstaller.close()
                    }
                    GlossyButton(stringResource(R.string.dualdeck_update_settings), Modifier.width(190.dp)) {
                        UpdateInstaller.openInstallPermission(context)
                    }
                    GlossyButton(
                        stringResource(R.string.dualdeck_update_retry),
                        Modifier.width(170.dp),
                        color = DualAccents.AccentDeep,
                    ) { UpdateInstaller.retryInstall(context) }
                }
                is State.Failed -> {
                    GlossyButton(stringResource(R.string.dualdeck_update_close), Modifier.width(150.dp)) {
                        UpdateInstaller.close()
                    }
                    UpdateInstaller.lastInfo?.let { info ->
                        GlossyButton(
                            stringResource(R.string.dualdeck_update_retry),
                            Modifier.width(170.dp),
                            color = DualAccents.AccentDeep,
                        ) { UpdateInstaller.start(context, info) }
                    }
                }
                State.Idle -> Unit
            }
        }
    }
}

/** What the scene shows for [state]: the fill, the title and the line under it. */
@Composable
private fun updateTexts(state: State, version: String): Triple<Float?, String, String> {
    val progress = when (state) {
        is State.Downloading -> state.progress
        else -> 1f
    }
    val title = when (state) {
        is State.Downloading -> stringResource(R.string.dualdeck_updating_title)
        State.Installing -> stringResource(R.string.dualdeck_update_installing)
        State.NeedsPermission -> stringResource(R.string.dualdeck_update_permission_title)
        is State.Failed -> stringResource(R.string.dualdeck_update_failed_title)
        State.Idle -> ""
    }
    val detail = when (state) {
        is State.Downloading -> state.progress?.let {
            stringResource(R.string.dualdeck_update_progress, version, (it * 100).toInt())
        } ?: stringResource(R.string.dualdeck_update_starting, version)
        State.Installing -> stringResource(R.string.dualdeck_update_installing_detail)
        State.NeedsPermission -> stringResource(R.string.dualdeck_update_permission_detail)
        is State.Failed -> state.message
        State.Idle -> ""
    }
    return Triple(progress, title, detail)
}

/** The update on the Downloads page, while it runs: its scene; a tap opens the full screen. */
@Composable
fun DualUpdateShowcase(modifier: Modifier = Modifier) {
    val state by UpdateInstaller.state.collectAsState()
    val version by UpdateInstaller.versionName.collectAsState()
    if (state == State.Idle) return
    val (progress, title, detail) = updateTexts(state, version)
    DualDownloadScene(
        progress = progress,
        running = state is State.Downloading,
        title = title,
        detail = detail,
        modifier = modifier.clickable { UpdateInstaller.shown.value = true },
    ) {
        Image(dualLogoPainter(), contentDescription = null, modifier = Modifier.fillMaxSize().padding(10.dp))
    }
}

/** True while an update is running or waiting for an answer. */
@Composable
fun rememberUpdateActive(): Boolean = UpdateInstaller.state.collectAsState().value != State.Idle

/**
 * "Update 45%" in the status bar while the update runs hidden. Tap to see it again.
 * Sized by the status bar's unit [u].
 */
@Composable
internal fun DualUpdateChip(u: androidx.compose.ui.unit.Dp) {
    val state by UpdateInstaller.state.collectAsState()
    val shown by UpdateInstaller.shown.collectAsState()
    if (state == State.Idle || shown) return
    val label = when (val s = state) {
        is State.Downloading -> stringResource(R.string.dualdeck_update_pill, ((s.progress ?: 0f) * 100).toInt())
        State.Installing -> stringResource(R.string.dualdeck_update_pill_installing)
        else -> stringResource(R.string.dualdeck_update_failed_title)
    }
    val fraction = (state as? State.Downloading)?.progress ?: 1f
    Box(
        Modifier
            .height(u * 24)
            .clip(RoundedCornerShape(50))
            .background(Brush.verticalGradient(listOf(Color(0xFF8D93A0), Color(0xFF5A5D66))))
            .clickable { UpdateInstaller.shown.value = true },
        contentAlignment = Alignment.CenterStart,
    ) {
        // The chip fills up with the download.
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent)),
                        size = size.copy(width = size.width * fraction.coerceIn(0f, 1f)),
                    )
                },
        )
        Text(
            label,
            color = Color.White,
            fontSize = (u.value * 13).sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = u * 12),
        )
    }
}
