package com.example.newsly.ui.weather

import androidx.compose.ui.graphics.Color

/** Plain-language names and emoji for WMO weather codes, as used by Open-Meteo. */
object WeatherText {
    fun condition(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80 -> "Light showers"
        81 -> "Showers"
        82 -> "Heavy showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "—"
    }

    fun emoji(code: Int, isDay: Boolean = true): String = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1 -> if (isDay) "🌤️" else "🌙"
        2 -> if (isDay) "⛅" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 61, 80 -> if (isDay) "🌦️" else "🌧️"
        56, 57, 63, 65, 66, 67, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "🌡️"
    }

    fun compass(degrees: Int): String {
        val points = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return points[((degrees % 360 + 360) % 360 * 16 + 180) / 360 % 16]
    }

    fun uvLevel(uv: Double): String = when {
        uv < 3 -> "Low"
        uv < 6 -> "Moderate"
        uv < 8 -> "High"
        uv < 11 -> "Very high"
        else -> "Extreme"
    }

    data class AqiBand(val label: String, val color: Color, val advice: String)

    /** US EPA Air Quality Index bands. */
    fun aqiBand(aqi: Int): AqiBand = when {
        aqi <= 50 -> AqiBand("Good", Color(0xFF2E9E5B), "Air quality is good. A great time to be outside.")
        aqi <= 100 -> AqiBand("Moderate", Color(0xFFD9A300), "Acceptable. Unusually sensitive people should limit long or heavy exertion outdoors.")
        aqi <= 150 -> AqiBand("Unhealthy for sensitive groups", Color(0xFFEF7A1A), "Children, older adults and people with heart or lung conditions should cut back on time outdoors.")
        aqi <= 200 -> AqiBand("Unhealthy", Color(0xFFE0412F), "Everyone may feel effects. Limit time outdoors and consider a mask.")
        aqi <= 300 -> AqiBand("Very unhealthy", Color(0xFF8E3FAF), "Health alert. Avoid outdoor exertion; keep windows closed.")
        else -> AqiBand("Hazardous", Color(0xFF7E1F33), "Emergency conditions. Stay indoors as much as possible.")
    }
}
