package app.gamenative.ui.model

internal object LibrarySortUtils {

    /**
     * The sort the library uses: the Shelf layout keeps its own pick and is recently played until one is made
     * there, as on Steam's home shelf; every other layout uses [userSort].
     */
    fun effectiveSortOption(
        shelf: Boolean,
        userSort: app.gamenative.ui.enums.SortOption,
        shelfSort: app.gamenative.ui.enums.SortOption?,
    ): app.gamenative.ui.enums.SortOption =
        if (shelf) shelfSort ?: app.gamenative.ui.enums.SortOption.RECENTLY_PLAYED else userSort

    fun <T> recentlyPlayedComparator(
        name: (T) -> String,
        isInstalled: (T) -> Boolean,
        lastPlayed: (T) -> Long,
    ): Comparator<T> {
        return compareBy<T> { entry ->
            if (isInstalled(entry)) 0 else 1
        }.thenByDescending { entry ->
            lastPlayed(entry)
        }.thenBy { entry ->
            name(entry).lowercase()
        }
    }
}
