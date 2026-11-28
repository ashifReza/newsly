package com.example.newsly.data.markets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Time span for a chart. */
enum class ChartRange(val label: String, internal val range: String, internal val interval: String) {
    DAY("1D", "1d", "5m"),
    WEEK("1W", "5d", "30m"),
    MONTH("1M", "1mo", "1d"),
    YEAR("1Y", "1y", "1d"),
    FIVE_YEARS("5Y", "5y", "1wk"),
}

data class PricePoint(val time: Instant, val value: Double)

/** A price with its chart for one [ChartRange]. Change is against the previous close (1D) or the range start. */
data class Quote(
    val symbol: String,
    val name: String,
    val price: Double,
    val currency: String,
    val change: Double,
    val changePercent: Double,
    val points: List<PricePoint>,
    val dayHigh: Double? = null,
    val dayLow: Double? = null,
    val previousClose: Double? = null,
    val yearHigh: Double? = null,
    val yearLow: Double? = null,
    val marketTime: Instant? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
)

data class Mover(val code: String, val price: Double, val changePercent: Double)

/** Dhaka Stock Exchange: DSEX through the last session, and the day's biggest movers. */
data class DseSnapshot(val dsex: Quote, val sessionDate: LocalDate?, val gainers: List<Mover>, val losers: List<Mover>)

/**
 * Market data with no API key:
 *  - Yahoo Finance's chart endpoint for indices, gold, silver, currencies and crypto. It is
 *    unofficial and its terms don't cover use in a published app; fine for development and
 *    personal use, like the Google News feeds.
 *  - The Dhaka Stock Exchange home page, which embeds DSEX's intraday series and every share's
 *    price. It is read from the page, so a redesign of dse.com.bd can break it; the app then
 *    just leaves that card out.
 */
class MarketRepository(private val client: OkHttpClient) {
    private val cache = HashMap<String, Pair<Instant, Quote>>()
    private val cacheLock = Mutex()
    private val permits = Semaphore(6) // Don't fire 25 requests at once.
    @Volatile private var dse: Pair<Instant, DseSnapshot>? = null

    suspend fun quote(symbol: String, name: String, range: ChartRange = ChartRange.DAY, force: Boolean = false): Quote {
        val key = "$symbol|$range"
        if (!force) cacheLock.withLock { cache[key] }?.let { (at, q) -> if (fresh(at)) return q }
        val q = permits.withPermit { fetchChart(symbol, name, range) }
        cacheLock.withLock { cache[key] = Instant.now() to q }
        return q
    }

    /** Several quotes at once; ones that fail are left out rather than failing the lot. */
    suspend fun quotes(items: List<Pair<String, String>>, range: ChartRange = ChartRange.DAY, force: Boolean = false): List<Quote> =
        coroutineScope {
            items.map { (symbol, name) -> async { runCatching { quote(symbol, name, range, force) }.getOrNull() } }
                .awaitAll().filterNotNull()
        }

    suspend fun dse(force: Boolean = false): DseSnapshot {
        dse?.let { (at, snap) -> if (!force && fresh(at)) return snap }
        val snap = fetchDse()
        dse = Instant.now() to snap
        return snap
    }

    private fun fresh(at: Instant) = Duration.between(at, Instant.now()) < Duration.ofMinutes(5)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Market data error (${response.code})")
            response.body?.string() ?: throw IOException("Empty response")
        }
    }

    private suspend fun fetchChart(symbol: String, name: String, range: ChartRange): Quote {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/".toHttpUrl().newBuilder()
            .addPathSegment(symbol)
            .addQueryParameter("range", range.range)
            .addQueryParameter("interval", range.interval)
            .build()
        val result = JSONObject(get(url.toString())).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val meta = result.getJSONObject("meta")
        val times = result.optJSONArray("timestamp") ?: JSONArray()
        val closes = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).optJSONArray("close") ?: JSONArray()
        val points = (0 until minOf(times.length(), closes.length()))
            .filter { !closes.isNull(it) }
            .map { PricePoint(Instant.ofEpochSecond(times.getLong(it)), closes.getDouble(it)) }
        val price = meta.optDouble("regularMarketPrice").takeIf { !it.isNaN() } ?: points.lastOrNull()?.value
            ?: throw IOException("No price for $symbol")
        val base = if (range == ChartRange.DAY) {
            meta.optDouble("previousClose").takeIf { !it.isNaN() } ?: meta.optDouble("chartPreviousClose")
        } else {
            points.firstOrNull()?.value ?: Double.NaN
        }
        val change = if (base.isNaN() || base == 0.0) 0.0 else price - base
        fun opt(key: String) = meta.optDouble(key).takeIf { !it.isNaN() }
        return Quote(
            symbol = symbol,
            name = name,
            price = price,
            currency = meta.optString("currency", "USD"),
            change = change,
            changePercent = if (base.isNaN() || base == 0.0) 0.0 else change / base * 100,
            points = points,
            dayHigh = opt("regularMarketDayHigh"),
            dayLow = opt("regularMarketDayLow"),
            previousClose = opt("previousClose") ?: opt("chartPreviousClose"),
            yearHigh = opt("fiftyTwoWeekHigh"),
            yearLow = opt("fiftyTwoWeekLow"),
            marketTime = meta.optLong("regularMarketTime").takeIf { it > 0 }?.let(Instant::ofEpochSecond),
            zone = runCatching { ZoneId.of(meta.getString("exchangeTimezoneName")) }.getOrDefault(ZoneId.systemDefault()),
        )
    }

    private suspend fun fetchDse(): DseSnapshot = withContext(Dispatchers.Default) {
        val html = get("https://www.dse.com.bd/")
        val zone = ZoneId.of("Asia/Dhaka")
        val sessionDate = Regex("""\\"sessionDate\\":\\"(\d{4}-\d{2}-\d{2})\\"""").find(html)
            ?.groupValues?.get(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val day = sessionDate ?: LocalDate.now(zone)

        val start = html.indexOf("initialIntraday")
        if (start < 0) throw IOException("DSE page has changed")
        val end = html.indexOf("]", start)
        val points = Regex("""\\"t\\":\\"(\d{2}):(\d{2})\\",\\"value\\":([\d.]+)""")
            .findAll(html.substring(start, end))
            .map { m ->
                val (h, min, v) = m.destructured
                PricePoint(day.atTime(LocalTime.of(h.toInt(), min.toInt())).atZone(zone).toInstant(), v.toDouble())
            }
            .toList()
        if (points.isEmpty()) throw IOException("No DSEX data")
        val open = points.first().value
        val last = points.last().value
        val dsex = Quote(
            symbol = "DSEX",
            name = "DSEX",
            price = last,
            currency = "BDT",
            change = last - open,
            changePercent = (last - open) / open * 100,
            points = points,
            dayHigh = points.maxOf { it.value },
            dayLow = points.minOf { it.value },
            marketTime = points.last().time,
            zone = zone,
        )

        // Every share's price: [code, ltp, ycp, open, high, low, close, volume, value, trades, percent, category, board, sector, assetType]
        val movers = runCatching {
            val p = html.indexOf("initialPrices")
            val rowsAt = html.indexOf("\\\"rows\\\":", p)
            val rowsEnd = html.indexOf("]]", rowsAt)
            val rows = JSONArray(html.substring(rowsAt + "\\\"rows\\\":".length, rowsEnd + 2).replace("\\\"", "\""))
            (0 until rows.length()).map { rows.getJSONArray(it) }
                .filter { it.optString(14) == "EQ" && it.optLong(7) > 0 && !it.isNull(10) }
                .map { Mover(it.getString(0), it.getDouble(1), it.getDouble(10)) }
        }.getOrDefault(emptyList())
        DseSnapshot(
            dsex = dsex,
            sessionDate = sessionDate,
            gainers = movers.sortedByDescending { it.changePercent }.take(5),
            losers = movers.sortedBy { it.changePercent }.take(5),
        )
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    }
}
