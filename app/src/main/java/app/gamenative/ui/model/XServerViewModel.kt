package app.gamenative.ui.model

import androidx.lifecycle.ViewModel
import app.gamenative.ui.data.XServerState
import com.winlator.core.WineInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class XServerViewModel : ViewModel() {
    private val _xServerState = MutableStateFlow(XServerState())
    val xServerState: StateFlow<XServerState> = _xServerState.asStateFlow()

    // fun setEnvVars(envVars: EnvVars) {
    //     _xServerState.update { currentState ->
    //         currentState.copy(envVars = envVars)
    //     }
    // }

    // fun setShortcut(shortcut: Shortcut?) {
    //     _xServerState.update { currentState ->
    //         currentState.copy(shortcut = shortcut)
    //     }
    // }

    fun setScreenSize(screenSize: String) {
        _xServerState.update { currentState ->
            currentState.copy(screenSize = screenSize)
        }
    }

    fun setWineInfo(wineInfo: WineInfo) {
        _xServerState.update { currentState ->
            currentState.copy(wineInfo = wineInfo)
        }
    }

    fun setGraphicsDriver(graphicsDriver: String) {
        _xServerState.update { currentState ->
            currentState.copy(graphicsDriver = graphicsDriver)
        }
    }

    fun setAudioDriver(audioDriver: String) {
        _xServerState.update { currentState ->
            currentState.copy(audioDriver = audioDriver)
        }
    }
}
