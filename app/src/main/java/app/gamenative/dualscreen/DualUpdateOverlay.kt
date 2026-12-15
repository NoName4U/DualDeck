package app.gamenative.dualscreen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
 * running in the background with a small progress pill in the corner, which brings it back.
 */
@Composable
fun DualUpdateOverlay() {
    val state by UpdateInstaller.state.collectAsState()
    val shown by UpdateInstaller.shown.collectAsState()
    val version by UpdateInstaller.versionName.collectAsState()
    val libraryUp by DualScreenLibrary.libraryVisible.collectAsState()
    if (state == State.Idle) return

    // A problem needs an answer, so it comes back even if hidden.
    LaunchedEffect(state) {
        if (state is State.Failed || state == State.NeedsPermission) UpdateInstaller.shown.value = true
        // Downloaded: the finishing chime.
        if (state == State.Installing) DualSounds.done()
    }

    DualThemeProvider {
        if (shown) {
            UpdateScreen(state, version)
        } else if (libraryUp) {
            // Only over the library, never over a game.
            Box(Modifier.fillMaxSize().navigationBarsPadding().padding(14.dp), contentAlignment = Alignment.BottomEnd) {
                UpdatePill(state)
            }
        }
    }
}

@Composable
private fun UpdateScreen(state: State, version: String) {
    val context = LocalContext.current
    val palette = LocalDualPalette.current
    BackHandler { UpdateInstaller.close() }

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

/** "Update 45%": the hidden update, still going. Tap to see it again. */
@Composable
private fun UpdatePill(state: State) {
    val palette = LocalDualPalette.current
    val label = when (state) {
        is State.Downloading -> stringResource(R.string.dualdeck_update_pill, ((state.progress ?: 0f) * 100).toInt())
        else -> stringResource(R.string.dualdeck_update_pill_installing)
    }
    Row(
        Modifier
            .height(40.dp)
            .chiclet(palette, RoundedCornerShape(50))
            .clickable { UpdateInstaller.shown.value = true }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(dualLogoPainter(), contentDescription = null, modifier = Modifier.height(24.dp).width(24.dp))
        Text(label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}
