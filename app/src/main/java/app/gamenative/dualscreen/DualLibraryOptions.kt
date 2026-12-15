package app.gamenative.dualscreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.gamenative.R
import app.gamenative.ui.data.LibraryState
import app.gamenative.ui.enums.AppFilter
import app.gamenative.ui.enums.SortOption

/** The library's filters and sort, laid out for the bottom touch screen. */
@Composable
fun DualLibraryOptions(
    state: LibraryState,
    isSteamConnected: Boolean,
    onClose: () -> Unit,
    onFilterChanged: (AppFilter) -> Unit,
    onSortOptionChanged: (SortOption) -> Unit,
    onSteamCollectionToggle: (String) -> Unit,
    onCuratedListToggle: (String) -> Unit,
) {
    val sections = buildList {
        add(
            DualOptionSection(
                stringResource(R.string.options_sort_by),
                SortOption.entries.map { option ->
                    DualOption(
                        label = stringResource(option.displayTextRes),
                        icon = null,
                        selected = state.currentSortOption == option,
                        onClick = { onSortOptionChanged(option) },
                    )
                },
            ),
        )
        add(filterSection(R.string.library_app_type, TYPE_FILTERS, state, onFilterChanged))
        add(filterSection(R.string.library_app_status, STATUS_FILTERS, state, onFilterChanged))
        if (isSteamConnected) {
            state.steamCollections?.takeIf { it.isNotEmpty() }?.let { collections ->
                add(
                    DualOptionSection(
                        stringResource(R.string.steam_collections_title),
                        collections.map { collection ->
                            DualOption(
                                label = collection.name,
                                icon = null,
                                selected = collection.id in state.selectedSteamCollectionIds,
                                onClick = { onSteamCollectionToggle(collection.id) },
                            )
                        },
                    ),
                )
            }
            state.curatedLists?.takeIf { it.isNotEmpty() }?.let { lists ->
                add(
                    DualOptionSection(
                        stringResource(R.string.curated_lists_title),
                        lists.map { list ->
                            DualOption(
                                label = list.name,
                                icon = null,
                                selected = list.id in state.selectedCuratedListIds,
                                onClick = { onCuratedListToggle(list.id) },
                            )
                        },
                    ),
                )
            }
        }
    }

    DualOptionsHost(
        title = stringResource(R.string.options_panel_title),
        summary = pluralStringResource(R.plurals.dualdeck_library_count, state.totalAppsInFilter, state.totalAppsInFilter),
        sections = sections,
        onClose = onClose,
    )
}

@Composable
private fun filterSection(
    titleRes: Int,
    filters: List<AppFilter>,
    state: LibraryState,
    onFilterChanged: (AppFilter) -> Unit,
) = DualOptionSection(
    stringResource(titleRes),
    filters.map { filter ->
        DualOption(
            label = stringResource(filter.displayTextRes),
            icon = filter.icon,
            selected = state.appInfoSortType.contains(filter),
            onClick = { onFilterChanged(filter) },
        )
    },
)

private val TYPE_FILTERS = listOf(
    AppFilter.GAME,
    AppFilter.APPLICATION,
    AppFilter.TOOL,
    AppFilter.DEMO,
    AppFilter.PLAYTEST,
)

private val STATUS_FILTERS = listOf(
    AppFilter.INSTALLED,
    AppFilter.SHARED,
    AppFilter.EXPIRED,
)
