package app.gamenative.ui.screen.library.components

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.gamenative.PrefManager
import app.gamenative.data.LibraryItem
import app.gamenative.ui.data.LibraryState
import app.gamenative.ui.enums.AppFilter
import app.gamenative.ui.screen.library.AppScreen
import java.util.EnumSet

@Composable
internal fun LibraryDetailPane(
    libraryItem: LibraryItem?,
    onClickPlay: (Boolean) -> Unit,
    onTestGraphics: () -> Unit,
    onPlayWithDiagnostics: () -> Unit,
    onBack: () -> Unit,
) {
    Surface {
        if (libraryItem == null) {
            val listState = rememberLazyGridState()
            val emptyState = remember {
                LibraryState(
                    appInfoList = emptyList(),
                    appInfoSortType = EnumSet.of(AppFilter.GAME),
                )
            }

            LibraryListPane(
                state = emptyState,
                listState = listState,
                currentLayout = PrefManager.libraryLayout,
                onPageChange = {},
                onNavigate = {},
                onRefresh = {},
            )
        } else {
            // a page opened over another one (a base game from its add-on) must not keep the other's state
            key(libraryItem.appId) {
                AppScreen(
                    libraryItem = libraryItem,
                    onClickPlay = onClickPlay,
                    onTestGraphics = onTestGraphics,
                    onPlayWithDiagnostics = onPlayWithDiagnostics,
                    onBack = onBack,
                )
            }
        }
    }
}
