package app.gamenative.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankTest {

    private data class Game(val name: String, val installed: Boolean)

    private fun rank(query: String, installedFirst: Boolean, vararg games: Game): List<String> =
        games.sortedWith(
            SearchRank.comparator(query, { it.name }, { it.installed }, installedFirst, compareBy { it.name }),
        ).map { it.name }

    @Test
    fun exactNameOfUninstalledGameBeatsInstalledPartialMatch() {
        val order = rank(
            "portal 2", true,
            Game("Portal Stories: Mel", true),
            Game("Portal 2", false),
            Game("Portal", true),
        )
        assertEquals("Portal 2", order.first())
    }

    @Test
    fun installedGoesFirstWhenMatchesAreEquallyGood() {
        val order = rank(
            "port", true,
            Game("Portal 2", false),
            Game("Portal Stories: Mel", true),
        )
        assertEquals(listOf("Portal Stories: Mel", "Portal 2"), order)
    }

    @Test
    fun withoutInstalledFirstCloserNameWins() {
        val order = rank(
            "port", false,
            Game("Portal Stories: Mel", true),
            Game("Portal 2", false),
        )
        assertEquals(listOf("Portal 2", "Portal Stories: Mel"), order)
    }

    @Test
    fun ignoresPunctuationAccentsAndCase() {
        assertTrue(SearchRank.score("The Witcher® 3: Wild Hunt", "witcher 3 wild") > 0)
        assertEquals(SearchRank.EXACT, SearchRank.score("Half-Life", "half life"))
        assertEquals(SearchRank.EXACT, SearchRank.score("Pokémon Café", "pokemon cafe"))
        assertEquals(SearchRank.ALL_WORD_STARTS, SearchRank.score("The Witcher 3: Wild Hunt", "wild witcher"))
        assertEquals(SearchRank.NONE, SearchRank.score("Celeste", "hollow"))
    }

    @Test
    fun startOfNameBeatsMiddleOfWord() {
        assertTrue(SearchRank.score("Doom Eternal", "doom") > SearchRank.score("Doombringer's Quest", "brin"))
        assertTrue(SearchRank.score("Hades", "had") > SearchRank.score("Shadow Tactics", "had"))
    }
}
