package com.example.newsly.data.rank

import com.example.newsly.data.Article
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** One news event: every story in the feed about it, and how significant it is. */
data class StoryEvent(
    val stories: List<Article>,
    /** The story to show for the event: the best-placed copy, preferring one with a photo. */
    val lead: Article,
    val score: Double,
    /** Distinct outlets covering it. */
    val outlets: Int,
)

/**
 * Ranks a feed by significance rather than by age. Newsly has no reader data, so significance
 * means editorial consensus: how many newsrooms covered the same event, how prominently each
 * placed it, how widely spread they are, and how recent it is.
 *
 * 1. Group stories about the same event. Headlines and summaries are reduced to their meaningful
 *    words (accents folded, common words dropped), weighted so rare words count more (IDF), and
 *    compared pairwise (cosine similarity) within 36 hours of each other. A pair is linked when
 *    their wording is very close, or fairly close and they share a name (person, place,
 *    organisation), or loosely close but share several rare names ("Eisenkot", "Nobel").
 *    Linked stories form one event.
 * 2. Score each event = breadth × reach × freshness, where
 *    - breadth sums each covering outlet's prominence: 0.4 for covering it at all, plus up to 0.6
 *      for placing it first in its own feed (0.6 / (1 + position)). Near-identical copies (a
 *      press release or wire story reprinted word for word) count once, not once per outlet.
 *    - reach adds 15% for each extra world region among the outlets, up to +60%.
 *    - freshness halves every 6 hours since the event's latest story.
 *
 * Nothing is removed from the feed; this only decides the order and the top story.
 * Tuned on real World and Dhaka feeds (Dec 2026); see StoryRankerTest.
 */
object StoryRanker {
    private val WINDOW: Duration = Duration.ofHours(36)
    private const val HALF_LIFE_HOURS = 6.0
    private const val SAME_TEXT = 0.8 // Cosine above which two copies are the same text.

    fun events(articles: List<Article>, regionOf: (String) -> String? = { null }, now: Instant = Instant.now()): List<StoryEvent> {
        if (articles.isEmpty()) return emptyList()
        val docs = articles.map { Doc(it) }
        val n = docs.size.toDouble()
        val wordIdf = idf(docs.map { it.words }, n)
        val nameIdf = idf(docs.map { it.names }, n)
        docs.forEach { d -> d.norm = sqrt(d.words.sumOf { w -> (wordIdf[w] ?: 0.0).pow(2) }) }

        fun similarity(a: Doc, b: Doc): Double {
            if (a.norm == 0.0 || b.norm == 0.0) return 0.0
            val shared = a.words.intersect(b.words)
            return shared.sumOf { (wordIdf[it] ?: 0.0).pow(2) } / (a.norm * b.norm)
        }

        // Union-find over linked pairs.
        val parent = IntArray(docs.size) { it }
        fun find(x: Int): Int { var i = x; while (parent[i] != i) { parent[i] = parent[parent[i]]; i = parent[i] }; return i }
        val sim = HashMap<Long, Double>()
        for (i in docs.indices) for (j in i + 1 until docs.size) {
            val a = docs[i]; val b = docs[j]
            val ta = a.article.publishedAt; val tb = b.article.publishedAt
            if (ta != null && tb != null && Duration.between(ta, tb).abs() > WINDOW) continue
            val c = similarity(a, b)
            if (c < 0.12) continue
            sim[i.toLong() * docs.size + j] = c
            val sharedNames = a.names.intersect(b.names).sumOf { nameIdf[it] ?: 0.0 }
            if (linked(c, sharedNames)) parent[find(i)] = find(j)
        }

        return docs.indices.groupBy(::find).values.map { members ->
            val stories = members.map { docs[it].article }
            // Breadth: each outlet counted once, at its best placement; verbatim copies count once.
            val distinct = mutableListOf<Int>()
            for (m in members.sortedBy { docs[it].article.rank ?: 10 }) {
                val dup = distinct.any { d -> (sim[minOf(d, m).toLong() * docs.size + maxOf(d, m)] ?: 0.0) >= SAME_TEXT }
                if (!dup) distinct += m
            }
            val breadth = distinct.groupBy { docs[it].article.sourceName }.values
                .sumOf { copies -> copies.maxOf { prominence(docs[it].article.rank) } }
            val regions = stories.mapNotNull { regionOf(it.sourceName) }.toSet().size
            val reach = 1 + 0.15 * (regions - 1).coerceIn(0, 4)
            val latest = stories.mapNotNull { it.publishedAt }.maxOrNull()
            val hours = latest?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) / 60.0 } ?: (HALF_LIFE_HOURS * 2)
            val freshness = 0.5.pow(hours / HALF_LIFE_HOURS)
            // A copy with a photo wins over a slightly better-placed one without (one position up).
            val lead = stories.maxBy { prominence(it.rank) + (if (it.imageUrl != null) 0.35 else 0.0) }
            StoryEvent(stories, lead, breadth * reach * freshness, stories.map { it.sourceName }.toSet().size)
        }.sortedByDescending { it.score }
    }

    /**
     * The feed in significance order: biggest event first, each event's stories together
     * (best-placed first), ties broken by time.
     */
    fun bySignificance(articles: List<Article>, regionOf: (String) -> String? = { null }, now: Instant = Instant.now()): List<Article> =
        events(articles, regionOf, now).flatMap { e ->
            listOf(e.lead) + (e.stories - e.lead).sortedWith(
                compareByDescending<Article> { prominence(it.rank) }.thenByDescending { it.publishedAt }
            )
        }

    /** [articles] with the most significant event's lead story moved to the front; otherwise unchanged. */
    fun withTopStoryFirst(articles: List<Article>, regionOf: (String) -> String? = { null }, now: Instant = Instant.now()): List<Article> {
        val top = events(articles, regionOf, now).firstOrNull()?.lead ?: return articles
        return listOf(top) + (articles - top)
    }

    internal fun linked(cosine: Double, sharedNameWeight: Double): Boolean =
        cosine >= 0.35 || (cosine >= 0.25 && sharedNameWeight > 0) || (cosine >= 0.12 && sharedNameWeight >= 6.0)

    internal fun prominence(rank: Int?): Double = 0.4 + 0.6 / (1 + (rank ?: 10))

    private fun idf(sets: List<Set<String>>, n: Double): Map<String, Double> {
        val df = HashMap<String, Int>()
        sets.forEach { s -> s.forEach { df.merge(it, 1, Int::plus) } }
        // ln((n + 1) / df) rather than ln(n / df): a word in every story still counts a little,
        // so tiny feeds (a handful of stories) can still be compared.
        return df.mapValues { (_, c) -> ln((n + 1) / c) }
    }

    private class Doc(val article: Article) {
        val words: Set<String>
        val names: Set<String>
        var norm = 0.0

        init {
            val title = clean(article.title)
            val summary = clean(article.description.orEmpty().take(300))
            words = words("$title $summary")
            names = names(title, isTitle = true) + names(summary, isTitle = false)
        }
    }

    /** Folds accents (Niño → Nino) and joins dotted acronyms (U.K. → UK). */
    private fun clean(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return ACRONYM.replace(folded) { it.value.replace(".", "") }
    }

    private fun words(text: String): Set<String> =
        TOKEN.findAll(text.lowercase()).mapNotNull { m -> normalise(m.value)?.takeUnless { it.all(Char::isDigit) } }.toSet()

    /**
     * Proper names: capitalised words that aren't capitalised just for starting a sentence, and
     * acronyms (UN, UK, NCP). Headlines in Title Case give no evidence, so only their acronyms count.
     */
    private fun names(text: String, isTitle: Boolean): Set<String> {
        val tokens = TOKEN.findAll(text).map { it.value }.toList()
        val titleCase = isTitle && tokens.size >= 4 && tokens.count { it.first().isUpperCase() } >= 0.6 * tokens.size
        val out = HashSet<String>()
        SENTENCE.split(text).forEach { sentence ->
            TOKEN.findAll(sentence).map { it.value }.forEachIndexed { i, raw ->
                val base = raw.replace(POSSESSIVE, "")
                val acronym = base.length >= 2 && base.all { it.isUpperCase() || it.isDigit() } && base.any(Char::isLetter)
                val name = !titleCase && i > 0 && base.length >= 3 && base.first().isUpperCase()
                if (acronym || name) normalise(base.lowercase(), keepShort = acronym)?.let(out::add)
            }
        }
        return out
    }

    private fun normalise(token: String, keepShort: Boolean = false): String? {
        var w = token.replace(POSSESSIVE, "").replace("’", "").replace("'", "")
        if (w.length < (if (keepShort) 2 else 3) || w in STOP) return null
        if (w.length > 4 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
        return w
    }

    private val TOKEN = Regex("[\\p{L}\\p{N}’']+")
    private val POSSESSIVE = Regex("[’']s$")
    private val SENTENCE = Regex("(?<=[.!?:])\\s+")
    private val ACRONYM = Regex("\\b(?:[A-Z]\\.){2,}")
    private val STOP = """
        the a an and or but of to in on at for from with by as is are was were be been being has have had it its this
        that these those after before over under into about than then there their they them he she his her you your we
        our not no new says said say will would can could may might more most who what when where why how all also just
        up out off one two three amid against during while via per year years day days week time first last top news
        live update latest video watch report reports
    """.split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
}
