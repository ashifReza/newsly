package com.example.newsly.data.markets

import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One official rate, e.g. 22 karat gold at ৳17,370 per gram. */
data class MetalRate(val grade: String, val perGram: Double) {
    /** Bhori (vori), the unit jewellers in Bangladesh quote. */
    val perBhori: Double get() = perGram * BHORI_GRAMS

    /** What a shop pays for old jewellery: the BAJUS rule is the selling price less 15%. */
    val buybackPerBhori: Double get() = perBhori * 0.85

    companion object {
        const val BHORI_GRAMS = 11.664
    }
}

/** Where the rates on screen came from. */
enum class RatesSource {
    /** Just read from bajus.org. */
    LIVE,
    /** BAJUS couldn't be reached or read; the last rates read successfully, saved on the device. */
    SAVED,
    /** Nothing has ever been read on this device and BAJUS is unreachable: rates shipped with the app. */
    BUILT_IN,
}

/** The official gold and silver rates set by the Bangladesh Jewellers Association (BAJUS). */
data class BajusRates(
    val date: LocalDate?,
    val gold: List<MetalRate>,
    val silver: List<MetalRate>,
    /** When these were read from bajus.org; null for the built-in rates. */
    val readAt: Instant? = null,
    val source: RatesSource = RatesSource.LIVE,
)

/** Somewhere to keep the last rates read successfully (SharedPreferences in the app). */
interface RatesStore {
    fun load(): String?
    fun save(value: String)
}

/**
 * Gets BAJUS rates and never leaves the screen empty:
 *  1. read bajus.org, trying a second time after a short pause if the first attempt fails;
 *  2. if that fails (site down, no connection, page redesigned), use the last rates read
 *     successfully on this device, saved in [store];
 *  3. if there are none, use [BUILT_IN], the rates when this version was built.
 * Every result says which of these it is ([BajusRates.source]), so the screen can say so.
 */
class BajusSource(
    private val fetchPage: suspend () -> String,
    private val store: RatesStore,
    private val retryDelayMs: Long = 1_500,
    private val now: () -> Instant = Instant::now,
) {
    suspend fun rates(): BajusRates {
        repeat(2) { attempt ->
            val live = runCatching { BajusParser.parse(fetchPage()) }.getOrNull()
            if (live != null) {
                val stamped = live.copy(readAt = now(), source = RatesSource.LIVE)
                runCatching { store.save(BajusCodec.encode(stamped)) }
                return stamped
            }
            if (attempt == 0) delay(retryDelayMs)
        }
        val saved = runCatching { store.load()?.let(BajusCodec::decode) }.getOrNull()
        return saved?.copy(source = RatesSource.SAVED) ?: BUILT_IN
    }

    companion object {
        /** BAJUS rates of 2 December 2026, used only until the app has read them once. Update with each release. */
        val BUILT_IN = BajusRates(
            date = LocalDate.of(2026, 12, 2),
            gold = listOf(MetalRate("22K", 17370.0), MetalRate("21K", 16590.0), MetalRate("18K", 14250.0), MetalRate("Traditional", 11615.0)),
            silver = listOf(MetalRate("22K", 275.0), MetalRate("21K", 265.0), MetalRate("18K", 225.0), MetalRate("Traditional", 170.0)),
            source = RatesSource.BUILT_IN,
        )
    }
}

/** A small line-based format for saving rates (kept free of Android classes so it can be unit tested). */
object BajusCodec {
    fun encode(r: BajusRates): String = buildString {
        append("v1|").append(r.date ?: "").append('|').append(r.readAt?.toEpochMilli() ?: "").append('\n')
        r.gold.forEach { append("G|").append(it.grade).append('|').append(it.perGram).append('\n') }
        r.silver.forEach { append("S|").append(it.grade).append('|').append(it.perGram).append('\n') }
    }

    fun decode(text: String): BajusRates? {
        val lines = text.lines().filter { it.isNotBlank() }
        val head = lines.firstOrNull()?.split('|') ?: return null
        if (head.size < 3 || head[0] != "v1") return null
        val gold = mutableListOf<MetalRate>()
        val silver = mutableListOf<MetalRate>()
        lines.drop(1).forEach { line ->
            val parts = line.split('|')
            val price = parts.getOrNull(2)?.toDoubleOrNull() ?: return@forEach
            when (parts[0]) {
                "G" -> gold += MetalRate(parts[1], price)
                "S" -> silver += MetalRate(parts[1], price)
            }
        }
        if (gold.isEmpty()) return null
        return BajusRates(
            date = head[1].takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            gold = gold,
            silver = silver,
            readAt = head[2].toLongOrNull()?.let(Instant::ofEpochMilli),
        )
    }
}

/**
 * Reads the rate table on https://www.bajus.org/gold-price. BAJUS has no data feed, so this
 * parses the page's HTML; if BAJUS redesigns the page, [parse] returns null and
 * [BajusSource] falls back to saved or built-in rates.
 *
 * The table has one row per grade:
 *   <h6> 22 KARAT Gold </h6> ... <span class="price">17,370 BDT/GRAM</span>
 * and the date is in the linked PDF's name, e.g. ".../Gold Price/2-Dec-2026 V2.pdf".
 */
object BajusParser {
    const val URL = "https://www.bajus.org/gold-price"

    private val ROW = Regex(
        """<h6>\s*((?:\d{2}\s*KARAT|TRADITIONAL)\s+(Gold|Silver))\s*</h6>.*?<span class="price">\s*([\d,.]+)\s*BDT/GRAM""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DATE = Regex("""Gold Price/(\d{1,2}-[A-Za-z]{3}-\d{4})""")

    fun parse(html: String): BajusRates? {
        val gold = mutableListOf<MetalRate>()
        val silver = mutableListOf<MetalRate>()
        ROW.findAll(html).forEach { m ->
            val label = m.groupValues[1]
            val price = m.groupValues[3].replace(",", "").toDoubleOrNull() ?: return@forEach
            if (price <= 0) return@forEach
            val grade = when {
                label.startsWith("TRADITIONAL", ignoreCase = true) -> "Traditional"
                else -> label.take(2) + "K" // "22 KARAT Gold" -> "22K"
            }
            val list = if (m.groupValues[2].equals("Gold", ignoreCase = true)) gold else silver
            if (list.none { it.grade == grade }) list += MetalRate(grade, price)
        }
        if (gold.isEmpty()) return null
        val date = DATE.find(html)?.groupValues?.get(1)?.let {
            runCatching { LocalDate.parse(it, DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH)) }.getOrNull()
        }
        return BajusRates(date, gold, silver)
    }
}
