package app.gamenative.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLoadPolicyTest {

    @Test
    fun loadingOnlyWhileNothingIsShown() {
        assertTrue(LibraryLoadPolicy.showLoading(shownItemCount = 0))
        assertFalse(LibraryLoadPolicy.showLoading(shownItemCount = 1))
        assertFalse(LibraryLoadPolicy.showLoading(shownItemCount = 240))
    }
}
