package app.gamenative.ui.model

/** Pure rules for how the library list loads and refreshes. */
internal object LibraryLoadPolicy {

    /**
     * Whether a filter pass shows the loading state (skeletons). Only while nothing is on
     * screen yet: once a list was shown, a refresh keeps it and updates it in place.
     */
    fun showLoading(shownItemCount: Int): Boolean = shownItemCount == 0
}
