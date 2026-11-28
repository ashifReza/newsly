package com.example.newsly.data.weather

import com.example.newsly.location.WeatherSpot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

data class CurrentWeather(
    val time: LocalDateTime,
    val temperature: Double,
    val feelsLike: Double,
    val code: Int,
    val isDay: Boolean,
    val humidity: Int,
    val dewPoint: Double,
    val precipitation: Double,
    val cloudCover: Int,
    val pressure: Double,
    val windSpeed: Double,
    val windDirection: Int,
    val windGusts: Double,
    val uvIndex: Double,
    val visibilityMeters: Double,
)

data class HourForecast(val time: LocalDateTime, val temperature: Double, val code: Int, val isDay: Boolean, val rainChance: Int)

data class DayForecast(
    val date: LocalDate,
    val code: Int,
    val high: Double,
    val low: Double,
    val rainChance: Int,
    val rainMm: Double,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
    val uvMax: Double,
    val windMax: Double,
)

/** Pollutants in μg/m³, plus the US Air Quality Index (0–500). */
data class AirQuality(
    val usAqi: Int,
    val pm25: Double,
    val pm10: Double,
    val ozone: Double,
    val no2: Double,
    val so2: Double,
    val co: Double,
    /** US AQI for the coming hours, for the "later today" line. */
    val nextHours: List<Pair<LocalDateTime, Int>>,
)

data class WeatherReport(
    val placeName: String?,
    val current: CurrentWeather,
    val hourly: List<HourForecast>,
    val daily: List<DayForecast>,
    /** Null if the air quality service failed; the forecast is still worth showing. */
    val air: AirQuality?,
    val fetchedAt: Instant,
) {
    fun isFresh(now: Instant = Instant.now()) = Duration.between(fetchedAt, now) < Duration.ofMinutes(15)
}

/**
 * Weather and air quality from Open-Meteo (open-meteo.com): free, no API key, CC BY 4.0
 * (the screen credits it). Only the rounded position from [WeatherSpot] is sent.
 */
class WeatherRepository(private val client: OkHttpClient) {
    @Volatile private var last: Pair<WeatherSpot, WeatherReport>? = null

    suspend fun report(spot: WeatherSpot, forceRefresh: Boolean = false): WeatherReport {
        last?.let { (s, r) -> if (!forceRefresh && s == spot && r.isFresh()) return r }
        val report = coroutineScope {
            val forecast = async { getJson(forecastUrl(spot)) }
            val air = async { runCatching { getJson(airUrl(spot)) }.getOrNull() }
            parse(spot.placeName, forecast.await(), air.await())
        }
        last = spot to report
        return report
    }

    /** The last report, if any, for showing straight away while a new one loads. */
    fun lastReport(): WeatherReport? = last?.second

    private fun forecastUrl(spot: WeatherSpot): HttpUrl = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
        .addQueryParameter("latitude", spot.latitude.toString())
        .addQueryParameter("longitude", spot.longitude.toString())
        .addQueryParameter(
            "current",
            "temperature_2m,apparent_temperature,weather_code,is_day,relative_humidity_2m,dew_point_2m,precipitation," +
                "cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility",
        )
        .addQueryParameter("hourly", "temperature_2m,weather_code,is_day,precipitation_probability")
        .addQueryParameter(
            "daily",
            "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum," +
                "sunrise,sunset,uv_index_max,wind_speed_10m_max",
        )
        .addQueryParameter("timezone", "auto")
        .addQueryParameter("forecast_days", "7")
        .build()

    private fun airUrl(spot: WeatherSpot): HttpUrl = "https://air-quality-api.open-meteo.com/v1/air-quality".toHttpUrl().newBuilder()
        .addQueryParameter("latitude", spot.latitude.toString())
        .addQueryParameter("longitude", spot.longitude.toString())
        .addQueryParameter("current", "us_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide")
        .addQueryParameter("hourly", "us_aqi")
        .addQueryParameter("timezone", "auto")
        .addQueryParameter("forecast_days", "2")
        .build()

    private suspend fun getJson(url: HttpUrl): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Weather service error (${response.code})")
            JSONObject(response.body?.string() ?: throw IOException("Empty weather response"))
        }
    }

    private fun parse(placeName: String?, f: JSONObject, a: JSONObject?): WeatherReport {
        val c = f.getJSONObject("current")
        val current = CurrentWeather(
            time = LocalDateTime.parse(c.getString("time")),
            temperature = c.getDouble("temperature_2m"),
            feelsLike = c.getDouble("apparent_temperature"),
            code = c.getInt("weather_code"),
            isDay = c.optInt("is_day", 1) == 1,
            humidity = c.optInt("relative_humidity_2m"),
            dewPoint = c.optDouble("dew_point_2m"),
            precipitation = c.optDouble("precipitation", 0.0),
            cloudCover = c.optInt("cloud_cover"),
            pressure = c.optDouble("pressure_msl"),
            windSpeed = c.optDouble("wind_speed_10m"),
            windDirection = c.optInt("wind_direction_10m"),
            windGusts = c.optDouble("wind_gusts_10m"),
            uvIndex = c.optDouble("uv_index", 0.0),
            visibilityMeters = c.optDouble("visibility"),
        )

        val h = f.getJSONObject("hourly")
        val hTime = h.getJSONArray("time")
        val hourly = (0 until hTime.length()).map { i ->
            HourForecast(
                time = LocalDateTime.parse(hTime.getString(i)),
                temperature = h.getJSONArray("temperature_2m").optDouble(i),
                code = h.getJSONArray("weather_code").optInt(i),
                isDay = h.getJSONArray("is_day").optInt(i, 1) == 1,
                rainChance = h.getJSONArray("precipitation_probability").optInt(i),
            )
        }
            // From the current hour, for the next 24 hours.
            .filter { !it.time.isBefore(current.time.withMinute(0)) }
            .take(24)

        val d = f.getJSONObject("daily")
        val dTime = d.getJSONArray("time")
        fun dateTime(key: String, i: Int) = d.getJSONArray(key).optString(i).takeIf { it.isNotEmpty() && it != "null" }
            ?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val daily = (0 until dTime.length()).map { i ->
            DayForecast(
                date = LocalDate.parse(dTime.getString(i)),
                code = d.getJSONArray("weather_code").optInt(i),
                high = d.getJSONArray("temperature_2m_max").optDouble(i),
                low = d.getJSONArray("temperature_2m_min").optDouble(i),
                rainChance = d.getJSONArray("precipitation_probability_max").optInt(i),
                rainMm = d.getJSONArray("precipitation_sum").optDouble(i, 0.0),
                sunrise = dateTime("sunrise", i),
                sunset = dateTime("sunset", i),
                uvMax = d.getJSONArray("uv_index_max").optDouble(i, 0.0),
                windMax = d.getJSONArray("wind_speed_10m_max").optDouble(i, 0.0),
            )
        }

        val air = a?.let {
            runCatching {
                val ac = it.getJSONObject("current")
                val ah = it.getJSONObject("hourly")
                val aTime = ah.getJSONArray("time")
                val aqi = ah.getJSONArray("us_aqi")
                AirQuality(
                    usAqi = ac.getInt("us_aqi"),
                    pm25 = ac.optDouble("pm2_5"),
                    pm10 = ac.optDouble("pm10"),
                    ozone = ac.optDouble("ozone"),
                    no2 = ac.optDouble("nitrogen_dioxide"),
                    so2 = ac.optDouble("sulphur_dioxide"),
                    co = ac.optDouble("carbon_monoxide"),
                    nextHours = (0 until aTime.length())
                        .mapNotNull { i -> if (aqi.isNull(i)) null else LocalDateTime.parse(aTime.getString(i)) to aqi.getInt(i) }
                        .filter { (t, _) -> t.isAfter(current.time) }
                        .take(24),
                )
            }.getOrNull()
        }
        return WeatherReport(placeName, current, hourly, daily, air, Instant.now())
    }
}
