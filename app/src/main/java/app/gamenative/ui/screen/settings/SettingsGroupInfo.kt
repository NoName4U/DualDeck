package app.gamenative.ui.screen.settings

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import app.gamenative.BuildConfig
import app.gamenative.Constants
import app.gamenative.R
import app.gamenative.ui.component.dialog.LibrariesDialog
import app.gamenative.ui.component.settings.SettingsMenuLink
import app.gamenative.ui.theme.settingsTileColors
import app.gamenative.utils.UpdateChecker
import app.gamenative.utils.UpdateInfo
import app.gamenative.utils.UpdateInstaller
import com.alorma.compose.settings.ui.SettingsGroup
import kotlinx.coroutines.launch

@Composable
fun SettingsGroupInfo() {
    SettingsGroup() {
        val uriHandler = LocalUriHandler.current
        var showLibrariesDialog by rememberSaveable { mutableStateOf(false) }

        LibrariesDialog(
            visible = showLibrariesDialog,
            onDismissRequest = { showLibrariesDialog = false },
        )

        UpdateRow()

        SettingsMenuLink(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.settings_info_source_title)) },
            subtitle = { Text(text = stringResource(R.string.settings_info_source_subtitle)) },
            onClick = { uriHandler.openUri(Constants.Misc.GITHUB_LINK) },
        )

        SettingsMenuLink(
            colors = settingsTileColors(),
            title = { Text(text = stringResource(R.string.settings_info_libraries_title)) },
            subtitle = { Text(text = stringResource(R.string.settings_info_libraries_subtitle)) },
            onClick = { showLibrariesDialog = true },
        )
    }
}

/** This build's number, and a tap to look for a newer DualDeck build and install it. */
@Composable
private fun UpdateRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<UpdateInfo?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }

    val build = if (BuildConfig.DUALDECK_BUILD > 0) {
        stringResource(R.string.dualdeck_update_build, BuildConfig.DUALDECK_BUILD)
    } else {
        stringResource(R.string.dualdeck_update_local_build)
    }
    SettingsMenuLink(
        colors = settingsTileColors(),
        title = { Text(text = stringResource(R.string.dualdeck_update_title)) },
        subtitle = { Text(text = status ?: "$build · ${stringResource(R.string.dualdeck_update_tap)}") },
        onClick = {
            if (checking || progress != null) return@SettingsMenuLink
            checking = true
            status = context.getString(R.string.dualdeck_update_checking)
            scope.launch {
                val info = UpdateChecker.checkForUpdate(context)
                checking = false
                status = when {
                    info == null -> context.getString(R.string.dualdeck_update_failed_check)
                    info.updateAvailable -> null.also { found = info }
                    else -> context.getString(R.string.dualdeck_update_none, build)
                }
            }
        },
    )

    val update = found
    if (update != null) {
        AlertDialog(
            onDismissRequest = { if (progress == null) found = null },
            title = { Text(stringResource(R.string.main_update_available_title)) },
            text = {
                val p = progress
                if (p != null) {
                    LinearProgressIndicator(progress = { p })
                } else {
                    Text(
                        stringResource(
                            R.string.main_update_available_message,
                            update.versionName,
                            update.releaseNotes?.let { "\n\n$it" } ?: "",
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = progress == null,
                    onClick = {
                        progress = 0f
                        scope.launch {
                            val ok = UpdateInstaller.downloadAndInstall(context, update.downloadUrl, update.versionName) {
                                progress = it
                            }
                            progress = null
                            found = null
                            if (!ok) status = context.getString(R.string.main_update_failed_message)
                        }
                    },
                ) { Text(stringResource(R.string.main_update_button)) }
            },
            dismissButton = {
                TextButton(enabled = progress == null, onClick = { found = null }) {
                    Text(stringResource(R.string.main_later_button))
                }
            },
        )
    }
}
