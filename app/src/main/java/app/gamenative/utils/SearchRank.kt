package app.gamenative.utils

import java.text.Normalizer

/**
 * Scores how well a game name matches a search query, so the closest names come first.
 *
 * Names and queries are compared after folding case and accents and treating punctuation as
 * spaces, so "witcher 3 wild" finds "The Witcher® 3: Wild Hunt" and "half life" finds
 * "Half-Life". A score of 0 means no match.
 */
object SearchRank {

    const val NONE = 0
    const val ALL_WORDS = 10
    const val ALL_WORD_STARTS = 20
    const val CONTAINS = 40
    const val WORD_START = 60
    const val PREFIX = 80
    const val EXACT = 100

    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")
    private val MARKS = Regex("\\p{M}+")

    fun normalize(text: CharSequence): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(MARKS, "")
            .lowercase()
            .replace(NON_ALNUM, " ")
            .trim()

    /** How closely [name] matches [query]; higher is better, [NONE] means it doesn't match. */
    fun score(name: String, query: String): Int {
        val q = normalize(query)
        if (q.isEmpty()) return NONE
        val n = normalize(name)
        if (n.isEmpty()) return NONE
        return when {
            n == q || n.removePrefix("the ") == q -> EXACT
            n.startsWith(q) || n.removePrefix("the ").startsWith(q) -> PREFIX
            " $n".contains(" $q") -> WORD_START
            n.contains(q) -> CONTAINS
            else -> {
                val words = n.split(' ')
                val terms = q.split(' ')
                when {
                    terms.all { t -> words.any { it.startsWith(t) } } -> ALL_WORD_STARTS
                    terms.all { t -> n.contains(t) } -> ALL_WORDS
                    // Fall back to the plain substring check the library always used, so nothing
                    // that matched before stops matching.
                    name.contains(query, ignoreCase = true) -> CONTAINS
                    else -> NONE
                }
            }
        }
    }

    /** How much of the name the query covers (0..1), to put "Portal" ahead of "Portal Stories: Mel". */
    fun coverage(name: String, query: String): Float {
        val n = normalize(name).length
        if (n == 0) return 0f
        return (normalize(query).length.toFloat() / n).coerceAtMost(1f)
    }

    /**
     * Orders search results best match first. With [installedFirst], an installed game goes ahead
     * of an uninstalled one only when both match equally well, so typing the name of an
     * uninstalled game still brings it to the top. Remaining ties fall back to [then].
     */
    fun <T> comparator(
        query: String,
        name: (T) -> String,
        isInstalled: (T) -> Boolean,
        installedFirst: Boolean,
        then: Comparator<T>,
    ): Comparator<T> {
        val scores = HashMap<String, Int>()
        val coverages = HashMap<String, Float>()
        val byScore = compareByDescending<T> { scores.getOrPut(name(it)) { score(name(it), query) } }
        val byInstalled = if (installedFirst) byScore.thenByDescending { isInstalled(it) } else byScore
        return byInstalled
            .thenByDescending { coverages.getOrPut(name(it)) { coverage(name(it), query) } }
            .then(then)
    }
}
