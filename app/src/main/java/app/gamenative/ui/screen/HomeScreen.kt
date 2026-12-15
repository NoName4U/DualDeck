package app.gamenative.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gamenative.ui.component.LocalBarBlur
import app.gamenative.ui.component.barBlurSource
import app.gamenative.ui.component.rememberBarBlurState
import app.gamenative.ui.enums.HomeDestination
import app.gamenative.ui.model.HomeViewModel
import app.gamenative.ui.screen.downloads.HomeDownloadsScreen
import app.gamenative.ui.screen.library.HomeLibraryScreen
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.ui.theme.ThemeBackdrop

@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    onClickExit: () -> Unit,
    onClickPlay: (String, Boolean) -> Unit,
    onTestGraphics: (String) -> Unit,
    onPlayWithDiagnostics: (String) -> Unit,
    onLogout: () -> Unit,
    onNavigateRoute: (String) -> Unit,
    onGoOnline: () -> Unit,
    isOffline: Boolean = false,
    isSteamConnected: Boolean = false,
) {
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()

    // Pressing back while logged in, confirm we want to close the app.
    BackHandler {
        if (homeState.currentDestination != HomeDestination.Library) {
            viewModel.onDestination(HomeDestination.Library)
        } else {
            onClickExit()
        }
    }

    val content: @Composable () -> Unit = {
        when (homeState.currentDestination) {
            HomeDestination.Library -> HomeLibraryScreen(
                onClickPlay = onClickPlay,
                onTestGraphics = onTestGraphics,
                onPlayWithDiagnostics = onPlayWithDiagnostics,
                onNavigateRoute = onNavigateRoute,
                onLogout = onLogout,
                onGoOnline = onGoOnline,
                onDownloadsClick = { viewModel.onDestination(HomeDestination.Downloads) },
                isOffline = isOffline,
                isSteamConnected = isSteamConnected,
            )
            HomeDestination.Downloads -> HomeDownloadsScreen(
                onBack = { viewModel.onDestination(HomeDestination.Library) },
                onClickPlay = onClickPlay,
                onTestGraphics = onTestGraphics,
                onPlayWithDiagnostics = onPlayWithDiagnostics,
            )
        }
    }
    val barBlur = rememberBarBlurState()
    if (PluviaTheme.hasBackdrop) {
        Box(modifier = Modifier.fillMaxSize()) {
            ThemeBackdrop(modifier = Modifier.barBlurSource(barBlur))
            if (barBlur == null) content() else CompositionLocalProvider(LocalBarBlur provides barBlur, content)
        }
    } else {
        if (barBlur == null) content() else CompositionLocalProvider(LocalBarBlur provides barBlur, content)
    }
}
