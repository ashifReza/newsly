package com.example.newsly.ui.weather

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.newsly.data.weather.AirQuality
import com.example.newsly.data.weather.DayForecast
import com.example.newsly.data.weather.HourForecast
import com.example.newsly.data.weather.WeatherReport
import com.example.newsly.ui.components.NewslyIcons
import com.example.newsly.ui.components.RefreshBox
import com.example.newsly.ui.components.WeatherSkeleton
import com.example.newsly.ui.theme.Newsly
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Weather tab: current conditions, the next 24 hours, 7 days, air quality and other stats. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(viewModel: WeatherViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // Runs when the tab is opened and whenever the reader comes back to the app on it.
    LifecycleStartEffect(viewModel) {
        viewModel.refreshIfStale()
        onStopOrDispose { }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refreshIfStale() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE · d MMMM", Locale.getDefault())).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = MaterialTheme.typography.labelSmall.fontSize * 0.08f),
                color = Newsly.colors.muted,
            )
            Text("Weather", style = MaterialTheme.typography.displaySmall, color = Newsly.colors.ink)
        }
        when (val state = ui.state) {
            WeatherState.Loading -> WeatherSkeleton()
            WeatherState.NeedsLocation -> Message(
                title = "Weather where you are",
                body = "Allow location to see the temperature, forecast and air quality for your area. Only a rounded position (about 1 km) is sent to the weather service.",
                action = "Allow location",
                onAction = { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
            )
            is WeatherState.Error -> Message(title = "No weather right now", body = state.message, action = "Try again", onAction = viewModel::refresh)
            is WeatherState.Ready -> RefreshBox(refreshing = ui.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                Report(state.report)
            }
        }
    }
}

@Composable
private fun Report(report: WeatherReport) {
    val today = report.daily.firstOrNull()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Now(report, today) }
        item { Hourly(report.hourly) }
        report.air?.let { air -> item { AirCard(air) } }
        item { Daily(report.daily) }
        item { Details(report, today) }
        item { Credit() }
    }
}

@Composable
private fun Now(report: WeatherReport, today: DayForecast?) {
    val c = Newsly.colors
    val now = report.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(NewslyIcons.Pin, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
            Text(
                report.placeName ?: "Your location",
                style = MaterialTheme.typography.titleSmall,
                color = c.ink,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${now.temperature.roundToInt()}°",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 84.sp, lineHeight = 88.sp, fontWeight = FontWeight.Bold),
                    color = c.ink,
                )
                Text(WeatherText.condition(now.code), style = MaterialTheme.typography.titleMedium, color = c.ink)
                Text(
                    buildString {
                        append("Feels like ${now.feelsLike.roundToInt()}°")
                        today?.let { append("  ·  H ${it.high.roundToInt()}°  L ${it.low.roundToInt()}°") }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.muted,
                )
            }
            Text(WeatherText.emoji(now.code, now.isDay), fontSize = 76.sp)
        }
    }
}

@Composable
private fun Hourly(hours: List<HourForecast>) {
    val c = Newsly.colors
    val timeFormat = DateTimeFormatter.ofPattern("h a", Locale.getDefault())
    Card(padding = PaddingValues(vertical = 16.dp)) {
        SectionTitle("Next 24 hours", Modifier.padding(horizontal = 18.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            items(hours.size) { i ->
                val h = hours[i]
                Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (i == 0) "Now" else h.time.format(timeFormat), style = MaterialTheme.typography.labelMedium, color = if (i == 0) c.ink else c.muted)
                    Text(WeatherText.emoji(h.code, h.isDay), fontSize = 24.sp)
                    Text("${h.temperature.roundToInt()}°", style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Text(
                        if (h.rainChance >= 10) "💧${h.rainChance}%" else " ",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF3B82C4),
                    )
                }
            }
        }
    }
}

@Composable
private fun AirCard(air: AirQuality) {
    val c = Newsly.colors
    val band = WeatherText.aqiBand(air.usAqi)
    val today = air.nextHours.firstOrNull()?.first?.toLocalDate()
    Card {
        SectionTitle("Air quality")
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${air.usAqi}", style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold), color = c.ink)
            Column(Modifier.padding(start = 14.dp)) {
                Text(
                    band.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(band.color).padding(horizontal = 12.dp, vertical = 5.dp),
                )
                Text("US AQI", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
            }
        }
        AqiScale(air.usAqi, Modifier.padding(top = 14.dp))
        Text(band.advice, style = MaterialTheme.typography.bodyMedium, color = c.ink, modifier = Modifier.padding(top = 12.dp))
        air.nextHours.maxByOrNull { it.second }?.let { (time, worst) ->
            if (WeatherText.aqiBand(worst).label != band.label) {
                Text(
                    "Later: up to $worst (${WeatherText.aqiBand(worst).label.lowercase()}) around ${time.format(DateTimeFormatter.ofPattern(if (time.toLocalDate() == today && time.hour > 0) "h a" else "EEE h a", Locale.getDefault()))}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        StatGrid(
            listOf(
                Stat("PM2.5", "${air.pm25.roundToInt()}", "μg/m³"),
                Stat("PM10", "${air.pm10.roundToInt()}", "μg/m³"),
                Stat("Ozone (O₃)", "${air.ozone.roundToInt()}", "μg/m³"),
                Stat("NO₂", "${air.no2.roundToInt()}", "μg/m³"),
                Stat("SO₂", "${air.so2.roundToInt()}", "μg/m³"),
                Stat("CO", "${air.co.roundToInt()}", "μg/m³"),
            ),
            columns = 3,
        )
    }
}

/** The AQI scale (0–300+) as a coloured bar with a marker at today's value. */
@Composable
private fun AqiScale(aqi: Int, modifier: Modifier = Modifier) {
    val ink = Newsly.colors.ink
    val stops = listOf(0, 50, 100, 150, 200, 300).map { WeatherText.aqiBand(it).color }
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val barHeight = 8.dp.toPx()
        val top = (size.height - barHeight) / 2
        drawRoundRect(
            Brush.horizontalGradient(stops),
            topLeft = Offset(0f, top),
            size = Size(size.width, barHeight),
            cornerRadius = CornerRadius(barHeight / 2),
        )
        val x = (aqi.coerceIn(0, 300) / 300f) * size.width
        drawCircle(Color.White, radius = size.height / 2, center = Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2))
        drawCircle(ink, radius = size.height / 2 - 2.dp.toPx(), center = Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2))
    }
}

@Composable
private fun Daily(days: List<DayForecast>) {
    val c = Newsly.colors
    val low = days.minOfOrNull { it.low } ?: 0.0
    val high = days.maxOfOrNull { it.high } ?: 1.0
    Card {
        SectionTitle("7-day forecast")
        Column(Modifier.padding(top = 6.dp)) {
            days.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (i == 0) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.titleSmall,
                        color = c.ink,
                        modifier = Modifier.width(58.dp),
                    )
                    Text(WeatherText.emoji(d.code), fontSize = 22.sp, modifier = Modifier.width(34.dp))
                    Text(
                        if (d.rainChance >= 10) "${d.rainChance}%" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF3B82C4),
                        modifier = Modifier.width(42.dp),
                    )
                    Text("${d.low.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.End, modifier = Modifier.width(34.dp))
                    RangeBar(d.low, d.high, low, high, Modifier.weight(1f).padding(horizontal = 10.dp))
                    Text("${d.high.roundToInt()}°", style = MaterialTheme.typography.titleSmall, color = c.ink, modifier = Modifier.width(34.dp))
                }
            }
        }
    }
}

/** A day's low–high span within the week's overall range. */
@Composable
private fun RangeBar(dayLow: Double, dayHigh: Double, weekLow: Double, weekHigh: Double, modifier: Modifier) {
    val track = if (Newsly.colors.isDark) Newsly.colors.line else Newsly.colors.soft // soft is nearly the card colour in dark mode
    val span = (weekHigh - weekLow).takeIf { it > 0 } ?: 1.0
    Canvas(modifier.height(6.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val start = ((dayLow - weekLow) / span * size.width).toFloat()
        val end = ((dayHigh - weekLow) / span * size.width).toFloat()
        drawRoundRect(
            Brush.horizontalGradient(listOf(Color(0xFF5BA4E6), Color(0xFFF2A33A)), startX = 0f, endX = size.width),
            topLeft = Offset(start, 0f),
            size = Size((end - start).coerceAtLeast(size.height), size.height),
            cornerRadius = r,
        )
    }
}

@Composable
private fun Details(report: WeatherReport, today: DayForecast?) {
    val now = report.current
    val time = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    val stats = buildList {
        add(Stat("Humidity", "${now.humidity}%", "Dew point ${now.dewPoint.roundToInt()}°"))
        add(Stat("Wind", "${now.windSpeed.roundToInt()} km/h", "From the ${WeatherText.compass(now.windDirection)}" + (today?.let { " · up to ${it.windMax.roundToInt()}" } ?: "")))
        add(Stat("Gusts", "${now.windGusts.roundToInt()} km/h", "Short bursts of wind"))
        add(Stat("UV index", "${now.uvIndex.roundToInt()}", "${WeatherText.uvLevel(now.uvIndex)} · peak ${today?.uvMax?.roundToInt() ?: "–"}"))
        add(Stat("Pressure", "${now.pressure.roundToInt()}", "hPa"))
        add(Stat("Visibility", if (now.visibilityMeters >= 10_000) "10+ km" else "${"%.1f".format(now.visibilityMeters / 1000)} km", ""))
        add(Stat("Cloud cover", "${now.cloudCover}%", ""))
        add(Stat("Rain today", "${"%.1f".format(today?.rainMm ?: 0.0)} mm", today?.let { "${it.rainChance}% chance" } ?: ""))
        today?.sunrise?.let { add(Stat("Sunrise", it.format(time), "")) }
        today?.sunset?.let { add(Stat("Sunset", it.format(time), "")) }
    }
    Card {
        SectionTitle("Today's details")
        Spacer(Modifier.height(12.dp))
        StatGrid(stats, columns = 2)
    }
}

private data class Stat(val label: String, val value: String, val note: String)

@Composable
private fun StatGrid(stats: List<Stat>, columns: Int) {
    val c = Newsly.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { s ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (c.isDark) c.background else c.soft).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(s.label, style = MaterialTheme.typography.labelSmall, color = c.muted)
                        Text(s.value, style = MaterialTheme.typography.titleMedium, color = c.ink)
                        if (s.note.isNotEmpty()) Text(s.note, style = MaterialTheme.typography.labelSmall, color = c.muted)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Credit() {
    val uri = LocalUriHandler.current
    Text(
        "Weather and air quality data by Open-Meteo.com (CC BY 4.0)",
        style = MaterialTheme.typography.labelSmall,
        color = Newsly.colors.muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable { uri.openUri("https://open-meteo.com/") }.padding(8.dp),
    )
}

@Composable
private fun Card(padding: PaddingValues = PaddingValues(18.dp), content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Newsly.colors.surface).padding(padding),
    ) { content() }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = MaterialTheme.typography.labelSmall.fontSize * 0.08f, fontWeight = FontWeight.Bold),
        color = Newsly.colors.muted,
        modifier = modifier,
    )
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Message(title: String, body: String, action: String, onAction: () -> Unit) {
    val c = Newsly.colors
    BoxWithConstraints(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("🌤️", fontSize = 56.sp)
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.ink, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
            TextButton(onClick = onAction) { Text(action, color = c.accentText, style = MaterialTheme.typography.titleSmall) }
        }
    }
}
