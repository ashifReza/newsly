package com.example.newsly.ui.markets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.newsly.data.markets.ChartRange
import com.example.newsly.data.markets.MarketCatalog
import com.example.newsly.data.markets.MetalRate
import com.example.newsly.data.markets.BajusRates
import com.example.newsly.data.markets.RatesSource
import java.time.ZoneId
import com.example.newsly.data.markets.Mover
import com.example.newsly.data.markets.Quote
import com.example.newsly.ui.components.MarketsSkeleton
import com.example.newsly.ui.components.NewslyIcons
import com.example.newsly.ui.components.RefreshBox
import com.example.newsly.ui.components.PillToggle
import com.example.newsly.ui.theme.Newsly
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Markets tab: dollar, gold and silver first, then the local market, world indices and crypto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketsScreen(viewModel: MarketsViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // Runs when the tab is opened and whenever the reader comes back to the app on it.
    LifecycleStartEffect(viewModel) {
        viewModel.refreshIfStale()
        onStopOrDispose { }
    }

    val detail = ui.detail
    if (detail != null) {
        BackHandler(onBack = viewModel::closeDetail)
        DetailScreen(detail, ui.data, onBack = viewModel::closeDetail, onRange = viewModel::setRange)
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE · d MMMM", Locale.getDefault())).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = MaterialTheme.typography.labelSmall.fontSize * 0.08f),
                color = Newsly.colors.muted,
            )
            Text("Markets", style = MaterialTheme.typography.displaySmall, color = Newsly.colors.ink)
        }
        val data = ui.data
        when {
            data == null && ui.loading -> MarketsSkeleton()
            data == null -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No market data right now", style = MaterialTheme.typography.titleLarge, color = Newsly.colors.ink)
                    Text(ui.error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Newsly.colors.muted, textAlign = TextAlign.Center)
                    TextButton(onClick = viewModel::refresh) { Text("Try again", color = Newsly.colors.accentText) }
                }
            }
            else -> RefreshBox(refreshing = ui.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item { SectionLabel("Dollar, gold & silver · ${data.countryName}") }
                    item { DollarCard(data, onOpen = viewModel::openDetail) }
                    // Shown with only the official rates if the world price feeds are down.
                    if (data.gold != null || data.bajus != null) item { MetalCard(data.gold, "Gold", data, onOpen = viewModel::openDetail) }
                    if (data.silver != null || data.bajus != null) item { MetalCard(data.silver, "Silver", data, onOpen = viewModel::openDetail) }

                    item { SectionLabel("${data.countryName} stock market") }
                    item { LocalMarketCard(data.local, data.countryName, onOpen = viewModel::openDetail) }

                    if (data.world.isNotEmpty()) {
                        item { SectionLabel("World markets") }
                        item { QuoteList(data.world, data, showLocal = false, onOpen = viewModel::openDetail) }
                    }
                    if (data.crypto.isNotEmpty()) {
                        item { SectionLabel("Crypto") }
                        item { QuoteList(data.crypto, data, showLocal = true, onOpen = viewModel::openDetail) }
                    }
                    item {
                        Text(
                            "Prices from Yahoo Finance and gold-api.com" +
                                (if (data.countryCode == "BD") ", official gold and silver rates from BAJUS, and the Dhaka Stock Exchange" else "") +
                                ". They may be delayed. Where no official rate is shown, local gold and silver figures are the " +
                                "world price converted, not shop prices. Not investment advice.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Newsly.colors.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DollarCard(data: MarketsData, onOpen: (Quote) -> Unit) {
    val c = Newsly.colors
    // In the US there's no exchange rate to show, so the Dollar Index is the headline.
    val usd = data.usdLocal ?: data.dollarIndex?.takeIf { data.currency == "USD" }
    val isIndex = usd != null && usd === data.dollarIndex
    Card(onClick = usd?.let { { onOpen(it) } }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge("$")
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("US dollar", style = MaterialTheme.typography.titleMedium, color = c.ink)
                Text(
                    when {
                        usd == null -> "Exchange rate unavailable right now"
                        isIndex -> "US Dollar Index: against major currencies"
                        data.rateInverted -> "1 ${data.currency} in USD"
                        else -> "1 USD in ${data.currency}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            }
            if (usd != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        when {
                            isIndex -> number(usd.price)
                            data.rateInverted -> money(usd.price, "USD")
                            else -> money(usd.price, data.currency)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = c.ink,
                    )
                    Change(usd)
                }
            }
        }
        usd?.let { Sparkline(it.points, it.change >= 0, Modifier.fillMaxWidth().height(44.dp).padding(top = 10.dp), it.previousClose) }
        data.dollarIndex?.takeIf { !isIndex }?.let { dxy ->
            HorizontalDivider(color = c.line, modifier = Modifier.padding(vertical = 12.dp))
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(dxy) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("World: US Dollar Index", style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Text("Dollar vs euro, yen, pound and others", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(number(dxy.price), style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Change(dxy)
                }
            }
        }
    }
}

@Composable
private fun MetalCard(quote: Quote?, label: String, data: MarketsData, onOpen: (Quote) -> Unit) {
    val c = Newsly.colors
    val perGram = quote?.let { data.toLocal(it.price / MarketCatalog.TROY_OUNCE_GRAMS) }
    val traditional = MarketCatalog.traditionalUnit(data.countryCode)
    // Without a chart there are still the official rates to open.
    Card(onClick = quote?.takeIf { it.points.isNotEmpty() || data.bajus != null }?.let { { onOpen(it) } }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(if (label == "Gold") "Au" else "Ag")
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium, color = c.ink)
                Text(
                    when {
                        quote == null -> "World price unavailable right now"
                        quote.spotPrice -> "World spot price per troy ounce"
                        else -> "World price per troy ounce"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            }
            if (quote != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(money(quote.price, "USD"), style = MaterialTheme.typography.titleLarge, color = c.ink)
                    // No chart means the chart feed is down, and with it the day's change.
                    if (quote.points.isNotEmpty()) Change(quote)
                }
            }
        }
        if (quote != null && quote.points.isNotEmpty()) {
            Sparkline(quote.points, quote.change >= 0, Modifier.fillMaxWidth().height(44.dp).padding(top = 10.dp), quote.previousClose)
        }
        val official = data.bajus?.let { if (label == "Gold") it.gold else it.silver }?.takeIf { it.isNotEmpty() }
        if (official != null) {
            OfficialRates(official, data.bajus, isGold = label == "Gold", worldPerGram = perGram)
        } else if (perGram != null && data.currency != "USD") {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Per gram in ${data.currency}", money(perGram, data.currency), Modifier.weight(1f))
                if (traditional != null) {
                    Tile("Per ${traditional.first} (${traditional.second} g)", money(perGram * traditional.second, data.currency), Modifier.weight(1f))
                } else {
                    Tile("Per ounce", money(perGram * MarketCatalog.TROY_OUNCE_GRAMS, data.currency), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LocalMarketCard(local: LocalMarket, countryName: String, onOpen: (Quote) -> Unit) {
    val c = Newsly.colors
    when (local) {
        is LocalMarket.Dse -> {
            val snap = local.snapshot
            val q = snap.dsex
            Card(onClick = { onOpen(q) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DSEX", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text(
                            "Dhaka Stock Exchange" + (snap.sessionDate?.let { " · " + it.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(number(q.price), style = MaterialTheme.typography.titleLarge, color = c.ink)
                        Change(q, suffix = " since open")
                    }
                }
                Sparkline(q.points, q.change >= 0, Modifier.fillMaxWidth().height(56.dp).padding(top = 10.dp), q.points.firstOrNull()?.value)
                if (snap.gainers.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Movers("Top gainers", snap.gainers, Modifier.weight(1f))
                        Movers("Top losers", snap.losers, Modifier.weight(1f))
                    }
                }
            }
        }
        is LocalMarket.Index -> QuoteList(local.quotes, null, showLocal = false, onOpen = onOpen)
        is LocalMarket.Unavailable -> Card {
            Text(
                if (local.supported) "Couldn't load $countryName's stock market right now. Pull down to try again."
                else "No free live data for $countryName's stock market yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )
        }
    }
}

@Composable
private fun Movers(title: String, movers: List<Mover>, modifier: Modifier) {
    val c = Newsly.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = c.muted)
        movers.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.code, style = MaterialTheme.typography.labelLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                ChangeText(m.changePercent)
            }
        }
    }
}

@Composable
private fun QuoteList(quotes: List<Quote>, data: MarketsData?, showLocal: Boolean, onOpen: (Quote) -> Unit) {
    val c = Newsly.colors
    Card(padding = PaddingValues(vertical = 6.dp)) {
        quotes.forEachIndexed { i, q ->
            if (i > 0) HorizontalDivider(color = c.line, modifier = Modifier.padding(horizontal = 18.dp))
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(q) }.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(q.name, style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val local = if (showLocal && data != null && data.currency != "USD") data.toLocal(q.price) else null
                    Text(
                        local?.let { "≈ " + money(it, data!!.currency) } ?: q.symbol.removePrefix("^").removeSuffix("-USD"),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        maxLines = 1,
                    )
                }
                Sparkline(q.points, q.change >= 0, Modifier.width(64.dp).height(28.dp), q.previousClose)
                Column(Modifier.width(112.dp), horizontalAlignment = Alignment.End) {
                    Text(if (q.currency == "USD" && showLocal) money(q.price, "USD") else number(q.price), style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1)
                    Change(q)
                }
            }
        }
    }
}

@Composable
private fun DetailScreen(detail: DetailState, data: MarketsData?, onBack: () -> Unit, onRange: (ChartRange) -> Unit) {
    val c = Newsly.colors
    val q = detail.quote
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(NewslyIcons.Back, "Back", tint = c.ink) }
            Text(detail.name, style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (q == null) {
                Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
                return@Column
            }
            // In Bangladesh the price people pay is the official BAJUS rate, so it leads; the world price follows.
            val isGold = q.symbol == MarketCatalog.GOLD
            val bajus = data?.bajus
            val official = when (q.symbol) {
                MarketCatalog.GOLD -> bajus?.gold
                MarketCatalog.SILVER -> bajus?.silver
                else -> null
            }?.takeIf { it.isNotEmpty() }
            if (bajus != null && official != null) {
                val top = official.first()
                Column {
                    Text(
                        wholeTaka(top.perBhori),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = c.ink,
                    )
                    Text(
                        "${top.grade} ${detail.name.lowercase()} per bhori · ${wholeTaka(top.perGram)} per gram",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.muted,
                    )
                }
                SectionLabel("World price per troy ounce")
            }
            val isCurrency = q.symbol.endsWith("=X")
            Text(
                if (isCurrency) money(q.price, q.currency) else if (q.currency == "USD" && !q.symbol.startsWith("^") && q.symbol != MarketCatalog.DOLLAR_INDEX) money(q.price, "USD") else number(q.price),
                style = if (official != null) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = c.ink,
            )
            if (q.points.isNotEmpty()) Change(q, suffix = when {
                q.symbol == "DSEX" -> " since open"
                detail.range == ChartRange.DAY -> " today"
                else -> " over ${detail.range.label}"
            })
            if (q.symbol != "DSEX") {
                PillToggle(
                    options = ChartRange.entries.map { it.label },
                    selected = detail.range.ordinal,
                    onSelect = { onRange(ChartRange.entries[it]) },
                )
            }
            if (q.points.isEmpty() && !detail.loading) {
                Text(
                    // Prices but no trades: the market is closed, as gold and silver are at weekends.
                    if (detail.range == ChartRange.DAY && !detail.failed) "The world market hasn’t traded today. Choose a longer range for the chart."
                    else "The world price chart isn’t available right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            } else Box(Modifier.fillMaxWidth().heightIn(min = 240.dp)) {
                if (q.points.isNotEmpty()) PriceChart(
                    points = q.points,
                    up = q.change >= 0,
                    zone = q.zone,
                    intraday = detail.range == ChartRange.DAY || detail.range == ChartRange.WEEK,
                    format = ::number,
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                )
                if (detail.loading) CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center).size(28.dp))
            }
            if (detail.failed && q.points.isNotEmpty()) Text("Couldn't load that range.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (q.points.isNotEmpty()) Text("Touch and drag the chart to read values.", style = MaterialTheme.typography.labelSmall, color = c.muted)

            if (bajus != null && official != null) {
                Card { OfficialRates(official, bajus, isGold = isGold, worldPerGram = data.toLocal(q.price / MarketCatalog.TROY_OUNCE_GRAMS), topPadding = 0.dp) }
            }

            val stats = buildList {
                q.previousClose?.let { add("Previous close" to number(it)) }
                q.dayHigh?.let { add("Day high" to number(it)) }
                q.dayLow?.let { add("Day low" to number(it)) }
                q.yearHigh?.let { add("52-week high" to number(it)) }
                q.yearLow?.let { add("52-week low" to number(it)) }
                if (official == null && data != null && data.currency != "USD" && (q.symbol == MarketCatalog.GOLD || q.symbol == MarketCatalog.SILVER)) {
                    data.toLocal(q.price / MarketCatalog.TROY_OUNCE_GRAMS)?.let { add("Per gram in ${data.currency}" to money(it, data.currency)) }
                }
            }
            stats.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, value) -> Tile(label, value, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Bangladesh's official jewellery prices from BAJUS, per gram and per bhori, with the
 * converted world price underneath for comparison.
 */
@Composable
private fun OfficialRates(rates: List<MetalRate>, source: BajusRates, isGold: Boolean, worldPerGram: Double?, topPadding: Dp = 14.dp) {
    val c = Newsly.colors
    Column(Modifier.fillMaxWidth().padding(top = topPadding)) {
        Text(
            "Official rate in Bangladesh · BAJUS" +
                (source.date?.let { " · " + it.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) } ?: ""),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = c.ink,
        )
        // Say plainly when these aren't fresh from bajus.org.
        val notice = when (source.source) {
            RatesSource.LIVE -> null
            RatesSource.SAVED -> "Couldn't reach BAJUS. Showing the rates last read" +
                (source.readAt?.let { " on " + it.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.getDefault())) } ?: "") +
                "; they may have changed since."
            RatesSource.BUILT_IN -> "Couldn't reach BAJUS. Showing the rates built into the app; they may be out of date."
        }
        notice?.let {
            Text(
                "⚠ $it",
                style = MaterialTheme.typography.bodySmall,
                color = c.ink,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(if (c.isDark) c.background else c.soft).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
            Text("", Modifier.weight(1f))
            Text("Per gram", style = MaterialTheme.typography.labelSmall, color = c.muted, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
            Text("Per bhori", style = MaterialTheme.typography.labelSmall, color = c.muted, textAlign = TextAlign.End, modifier = Modifier.width(112.dp))
        }
        rates.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = c.line)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.grade, style = MaterialTheme.typography.titleSmall, color = c.ink, modifier = Modifier.weight(1f))
                Text(wholeTaka(r.perGram), style = MaterialTheme.typography.bodyMedium, color = c.ink, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                Text(wholeTaka(r.perBhori), style = MaterialTheme.typography.titleSmall, color = c.ink, textAlign = TextAlign.End, modifier = Modifier.width(112.dp))
            }
        }
        if (isGold) {
            rates.firstOrNull()?.let { top ->
                Text(
                    "Selling old jewellery: shops pay 15% less (BAJUS rule), e.g. ${top.grade} ${wholeTaka(top.buybackPerBhori)} per bhori.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        worldPerGram?.let {
            Text(
                "World spot price in taka: ${wholeTaka(it)} per gram (pure metal, before VAT and making charges).",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun wholeTaka(v: Double): String = "৳" + NumberFormat.getIntegerInstance(Locale.getDefault()).format(Math.round(v))

// ---- small pieces ----

@Composable
private fun Change(q: Quote, suffix: String = "") {
    val up = q.change >= 0
    Text(
        "${if (up) "▲" else "▼"} ${number(abs(q.change), decimalsFor(q.price))} (${"%.2f".format(abs(q.changePercent))}%)$suffix",
        style = MaterialTheme.typography.labelMedium,
        color = if (up) MarketColors.upText() else MarketColors.downText(),
        maxLines = 1,
    )
}

@Composable
private fun ChangeText(percent: Double) {
    val up = percent >= 0
    Text(
        "${if (up) "▲" else "▼"} ${"%.1f".format(abs(percent))}%",
        style = MaterialTheme.typography.labelMedium,
        color = if (up) MarketColors.upText() else MarketColors.downText(),
    )
}

@Composable
private fun Badge(text: String) {
    val c = Newsly.colors
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(if (c.isDark) c.background else c.soft), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = c.ink)
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    val c = Newsly.colors
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (c.isDark) c.background else c.soft).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 1)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = MaterialTheme.typography.labelSmall.fontSize * 0.08f, fontWeight = FontWeight.Bold),
        color = Newsly.colors.muted,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
    )
}

@Composable
private fun Card(onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(18.dp), content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Newsly.colors.surface)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
    ) { content() }
}

private fun decimalsFor(price: Double) = if (abs(price) < 10) 4 else 2

/** 2 decimals, or 4 under 10 (exchange rates, XRP, DOGE...), where 2 would round small moves to 0.00. */
fun number(v: Double, decimals: Int = decimalsFor(v)): String {
    val f = NumberFormat.getNumberInstance(Locale.getDefault())
    val d = decimals
    f.minimumFractionDigits = d
    f.maximumFractionDigits = d
    return f.format(v)
}

private val SYMBOLS = mapOf("USD" to "$", "BDT" to "৳", "INR" to "₹", "EUR" to "€", "GBP" to "£", "JPY" to "¥", "CNY" to "¥", "KRW" to "₩", "PKR" to "Rs ", "NGN" to "₦", "TRY" to "₺", "PHP" to "₱")

fun money(v: Double, currency: String): String = (SYMBOLS[currency] ?: "$currency ") + number(v)
