package app.gamenative.ui.screen.login

import app.gamenative.ui.util.SnackbarManager
import android.view.KeyEvent
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import app.gamenative.service.store.StoreGames
import app.gamenative.ui.screen.auth.AmazonOAuthActivity
import app.gamenative.ui.screen.auth.EpicOAuthActivity
import app.gamenative.ui.screen.auth.GOGOAuthActivity
import app.gamenative.utils.PlatformOAuthHandlers
import app.gamenative.R
import app.gamenative.enums.LoginResult
import app.gamenative.enums.LoginScreen
import app.gamenative.ui.enums.ConnectionState
import app.gamenative.ui.model.UserLoginViewModel

/**
 * Modifier that allows D-pad up/down and B-button to escape focus from a text field,
 * which otherwise consumes these events for cursor movement.
 */
fun Modifier.dpadFocusEscape(
    focusManager: FocusManager,
    keyboardController: androidx.compose.ui.platform.SoftwareKeyboardController?,
    onUp: (() -> Unit)? = { focusManager.moveFocus(FocusDirection.Up) },
    onDown: (() -> Unit)? = { focusManager.moveFocus(FocusDirection.Down) },
): Modifier = onPreviewKeyEvent { keyEvent ->
    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
        when (keyEvent.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                onDown?.invoke()
                onDown != null
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                onUp?.invoke()
                onUp != null
            }
            KeyEvent.KEYCODE_BUTTON_B -> {
                keyboardController?.hide()
                focusManager.clearFocus()
                true
            }
            else -> false
        }
    } else {
        false
    }
}

@Composable
fun UserLoginScreen(
    connectionState: ConnectionState,
    viewModel: UserLoginViewModel = viewModel(),
    onRetryConnection: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    // Counts sign-ins to other stores, so the setup rechecks its ticks; it stays open until Done.
    var platformSignIns by remember { mutableIntStateOf(0) }
    val lifecycleScope = LocalLifecycleOwner.current.lifecycleScope
    val snackBarHostState = remember { SnackbarHostState() }
    val userLoginState by viewModel.loginState.collectAsState()

    val gogOAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) {
            val message = result.data?.getStringExtra(GOGOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.gog_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        val code = result.data?.getStringExtra(GOGOAuthActivity.EXTRA_AUTH_CODE)
        if (code == null) {
            val message = result.data?.getStringExtra(GOGOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.gog_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        lifecycleScope.launch {
            PlatformOAuthHandlers.handleGogAuthentication(
                context = context,
                authCode = code,
                coroutineScope = lifecycleScope,
                onLoadingChange = { },
                onError = { msg ->
                    if (msg != null) {
                        SnackbarManager.show(msg)
                    }
                },
                onSuccess = {
                    SnackbarManager.show(context.getString(R.string.gog_login_success_title))
                    platformSignIns++
                },
                onDialogClose = { },
            )
        }
    }

    val epicOAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) {
            val message = result.data?.getStringExtra(EpicOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.epic_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        val code = result.data?.getStringExtra(EpicOAuthActivity.EXTRA_AUTH_CODE)
        if (code == null) {
            val message = result.data?.getStringExtra(EpicOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.epic_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        lifecycleScope.launch {
            PlatformOAuthHandlers.handleEpicAuthentication(
                context = context,
                authCode = code,
                coroutineScope = lifecycleScope,
                onLoadingChange = { },
                onError = { msg ->
                    if (msg != null) {
                        SnackbarManager.show(msg)
                    }
                },
                onSuccess = {
                    SnackbarManager.show(context.getString(R.string.epic_login_success_title))
                    platformSignIns++
                },
                onDialogClose = { },
            )
        }
    }

    val amazonOAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) {
            val message = result.data?.getStringExtra(AmazonOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.amazon_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        val code = result.data?.getStringExtra(AmazonOAuthActivity.EXTRA_AUTH_CODE)
        if (code == null) {
            val message = result.data?.getStringExtra(AmazonOAuthActivity.EXTRA_ERROR)
                ?: context.getString(R.string.amazon_login_cancel)
            SnackbarManager.show(message)
            return@rememberLauncherForActivityResult
        }
        lifecycleScope.launch {
            PlatformOAuthHandlers.handleAmazonAuthentication(
                context = context,
                authCode = code,
                coroutineScope = lifecycleScope,
                onLoadingChange = { },
                onError = { msg ->
                    if (msg != null) {
                        SnackbarManager.show(msg)
                    }
                },
                onSuccess = {
                    SnackbarManager.show(context.getString(R.string.amazon_login_success_title))
                    platformSignIns++
                },
                onDialogClose = { },
            )
        }
    }

    LaunchedEffect(userLoginState.loginScreen, userLoginState.isLoggingIn, connectionState, userLoginState.isQrFailed) {
        if (connectionState == ConnectionState.CONNECTED && userLoginState.isLoggingIn.not()) {
            if (userLoginState.loginScreen != LoginScreen.TWO_FACTOR) {
                if (userLoginState.loginScreen != LoginScreen.QR) {
                    viewModel.onShowLoginScreen(LoginScreen.QR)
                } else if (userLoginState.isQrFailed) {
                    viewModel.onQrRetry()
                }
            } else if (userLoginState.loginResult == LoginResult.Failed) {
                if (userLoginState.lastTwoFactorMethod == "steam_guard") {
                    viewModel.onCredentialLogin()
                } else {
                    viewModel.useGuardTotp()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackEvents.collect { message ->
            snackBarHostState.showSnackbar(message)
        }
    }

    Box(Modifier.fillMaxSize()) {
        app.gamenative.dualscreen.DualSetupScreen(
            steam = app.gamenative.dualscreen.SetupSteam(
                connection = connectionState,
                login = userLoginState,
                onUsername = viewModel::setUsername,
                onPassword = viewModel::setPassword,
                onRememberSession = viewModel::setRememberSession,
                onSignIn = viewModel::onCredentialLogin,
                onTwoFactor = viewModel::setTwoFactorCode,
                onTwoFactorSignIn = viewModel::submit,
                onUseGuardCode = viewModel::useGuardTotp,
                onQrRetry = viewModel::onQrRetry,
                onRetryConnection = onRetryConnection,
            ),
            signIns = platformSignIns,
            onLaunchEpic = { epicOAuthLauncher.launch(Intent(context, EpicOAuthActivity::class.java)) },
            onLaunchGog = { gogOAuthLauncher.launch(Intent(context, GOGOAuthActivity::class.java)) },
            onLaunchAmazon = { amazonOAuthLauncher.launch(Intent(context, AmazonOAuthActivity::class.java)) },
            onLaunchStore = { store -> StoreGames.startSignIn(context, store) { platformSignIns++ } },
            onFinish = onFinish,
        )
        SnackbarHost(hostState = snackBarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }
}
