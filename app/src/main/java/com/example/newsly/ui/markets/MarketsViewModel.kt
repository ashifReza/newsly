package com.example.newsly.ui.markets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.newsly.NewsApplication
import com.example.newsly.data.markets.ChartRange
import com.example.newsly.data.markets.DseSnapshot
import com.example.newsly.data.markets.MarketCatalog
import com.example.newsly.data.markets.MarketRepository
import com.example.newsly.data.markets.Quote
import com.example.newsly.location.LocationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** The country's market: DSE for Bangladesh, an index from [MarketCatalog] elsewhere, or none. */
sealed interface LocalMarket {
    data class Dse(val snapshot: DseSnapshot) : LocalMarket
    data class Index(val quotes: List<Quote>) : LocalMarket
    /** [supported]: the app has a source for this country, but it couldn't be loaded just now. */
    data class Unavailable(val supported: Boolean) : LocalMarket
}

data class MarketsData(
    val countryCode: String,
    val countryName: String,
    val currency: String,
    /** The dollar rate: 1 USD in the local currency, or 1 local unit in USD if [rateInverted]; null in the US. */
    val usdLocal: Quote?,
    val rateInverted: Boolean,
    val dollarIndex: Quote?,
    val gold: Quote?,
    val silver: Quote?,
    /** Official BAJUS rates; Bangladesh only. */
    val bajus: com.example.newsly.data.markets.BajusRates?,
    val local: LocalMarket,
    val world: List<Quote>,
    val crypto: List<Quote>,
    val fetchedAt: Instant,
) {
    /** Converts a USD amount to the local currency, if we have a rate. */
    fun toLocal(usd: Double): Double? = when {
        currency == "USD" -> usd
        rateInverted -> usdLocal?.price?.takeIf { it > 0 }?.let { usd / it }
        else -> usdLocal?.price?.let { usd * it }
    }
}

data class MarketsUiState(
    val data: MarketsData? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    /** The instrument open in the detail chart. */
    val detail: DetailState? = null,
)

data class DetailState(
    val symbol: String,
    val name: String,
    val range: ChartRange,
    val quote: Quote?,
    val loading: Boolean,
    val failed: Boolean = false,
)

class MarketsViewModel(
    private val repository: MarketRepository,
    private val locationProvider: LocationProvider,
) : ViewModel() {
    private val _ui = MutableStateFlow(MarketsUiState())
    val ui: StateFlow<MarketsUiState> = _ui.asStateFlow()
    private var loadJob: Job? = null
    private var detailJob: Job? = null

    init {
        load(force = false)
    }

    fun refresh() = load(force = true)

    fun refreshIfStale() {
        val at = _ui.value.data?.fetchedAt
        if (at == null || Duration.between(at, Instant.now()) > Duration.ofMinutes(5)) load(force = false)
    }

    private fun load(force: Boolean) {
        if (loadJob?.isActive == true && !force) return
        loadJob?.cancel()
        _ui.update { it.copy(loading = it.data == null, refreshing = it.data != null, error = null) }
        loadJob = viewModelScope.launch {
            runCatching {
                val place = locationProvider.quickPlace()
                val cc = place.countryCode.uppercase()
                val currency = MarketCatalog.currencyFor(cc)
                val inverted = MarketCatalog.quotedAgainstUsd(currency)
                val usd = async {
                    if (currency == "USD") null
                    else runCatching {
                        if (inverted) repository.quote(MarketCatalog.inUsd(currency), "$currency in US dollars", force = force)
                        else repository.quote(MarketCatalog.usdTo(currency), "US dollar in $currency", force = force)
                    }.getOrNull()
                }
                val dxy = async { runCatching { repository.quote(MarketCatalog.DOLLAR_INDEX, "US Dollar Index", force = force) }.getOrNull() }
                val gold = async { runCatching { repository.metal(MarketCatalog.GOLD, MarketCatalog.GOLD_SPOT, "Gold", force) }.getOrNull() }
                val silver = async { runCatching { repository.metal(MarketCatalog.SILVER, MarketCatalog.SILVER_SPOT, "Silver", force) }.getOrNull() }
                val bajus = async { if (cc == "BD") runCatching { repository.bajus(force) }.getOrNull() else null }
                val local = async {
                    if (cc == "BD") {
                        runCatching<LocalMarket> { LocalMarket.Dse(repository.dse(force)) }.getOrDefault(LocalMarket.Unavailable(supported = true))
                    } else {
                        repository.quotes(MarketCatalog.localIndicesFor(cc), force = force)
                            .takeIf { it.isNotEmpty() }?.let { LocalMarket.Index(it) }
                            ?: LocalMarket.Unavailable(supported = MarketCatalog.localIndicesFor(cc).isNotEmpty())
                    }
                }
                val world = async { repository.quotes(MarketCatalog.world, force = force) }
                val crypto = async { repository.quotes(MarketCatalog.crypto, force = force) }
                MarketsData(
                    countryCode = cc,
                    countryName = place.countryName,
                    currency = currency,
                    usdLocal = usd.await(),
                    rateInverted = inverted,
                    dollarIndex = dxy.await(),
                    gold = gold.await(),
                    silver = silver.await(),
                    bajus = bajus.await(),
                    local = local.await(),
                    world = world.await(),
                    crypto = crypto.await(),
                    fetchedAt = Instant.now(),
                )
            }.onSuccess { data ->
                val nothing = data.world.isEmpty() && data.crypto.isEmpty() && data.gold == null && data.bajus == null
                _ui.update {
                    if (nothing && it.data == null) it.copy(loading = false, refreshing = false, error = OFFLINE)
                    else it.copy(data = if (nothing) it.data else data, loading = false, refreshing = false)
                }
            }.onFailure {
                _ui.update { it.copy(loading = false, refreshing = false, error = if (it.data == null) OFFLINE else null) }
            }
        }
    }

    /** Opens the detail chart for an instrument, starting from the quote already on screen. */
    fun openDetail(quote: Quote) {
        val detail = DetailState(quote.symbol, quote.name, ChartRange.DAY, quote, loading = false)
        _ui.update { it.copy(detail = detail) }
        // No trades today (weekends, holidays) or the chart feed was down: open on the week, so there's a chart to see.
        if (quote.points.isEmpty()) loadRange(detail, ChartRange.WEEK)
    }

    fun closeDetail() {
        detailJob?.cancel()
        _ui.update { it.copy(detail = null) }
    }

    fun setRange(range: ChartRange) {
        val detail = _ui.value.detail ?: return
        if (detail.range == range && detail.quote != null) return
        // DSEX only has the last session's intraday series.
        if (detail.symbol == "DSEX") return
        loadRange(detail, range)
    }

    private fun loadRange(detail: DetailState, range: ChartRange) {
        detailJob?.cancel()
        _ui.update { it.copy(detail = detail.copy(range = range, loading = true, failed = false)) }
        detailJob = viewModelScope.launch {
            val quote = runCatching { repository.quote(detail.symbol, detail.name, range) }.getOrNull()
            _ui.update { s ->
                val d = s.detail ?: return@update s
                if (d.symbol != detail.symbol || d.range != range) s
                else {
                    // Longer ranges only change the chart and the change figure; day stats
                    // (previous close, day and 52-week high/low) stay those from the 1D quote.
                    val merged = quote?.let { q ->
                        val day = d.quote
                        if (day == null) q else {
                            val withStats = q.copy(
                                previousClose = day.previousClose ?: q.previousClose,
                                dayHigh = day.dayHigh ?: q.dayHigh, dayLow = day.dayLow ?: q.dayLow,
                                yearHigh = day.yearHigh ?: q.yearHigh, yearLow = day.yearLow ?: q.yearLow,
                            )
                            // Gold and silver keep the live spot price; the range's % move (from the
                            // futures chart) is applied to it.
                            if (!day.spotPrice) withStats else {
                                val base = day.price / (1 + q.changePercent / 100)
                                withStats.copy(price = day.price, change = day.price - base, spotPrice = true)
                            }
                        }
                    }
                    s.copy(detail = d.copy(quote = merged ?: d.quote, loading = false, failed = quote == null))
                }
            }
        }
    }

    companion object {
        private const val OFFLINE = "Couldn't load market data. Check your connection and try again."

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as NewsApplication).container
                MarketsViewModel(container.marketRepository, container.locationProvider)
            }
        }
    }
}
