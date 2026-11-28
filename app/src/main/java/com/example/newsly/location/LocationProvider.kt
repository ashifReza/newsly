package com.example.newsly.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class UserLocation(
    val city: String?,
    val countryCode: String,
    val countryName: String,
    /** True when we only know the country (no permission, or no fix). */
    val isApproximate: Boolean,
)

/** A position for weather lookups, rounded to about 1 km, with the place's name. */
data class WeatherSpot(val latitude: Double, val longitude: Double, val placeName: String?)

/**
 * Resolves the user's city and country. Only ever keeps the place name; coordinates leave
 * this class only for weather ([weatherSpot]), rounded to about 1 km.
 *
 * Fallback order: device location + Geocoder → SIM/network country → device locale.
 */
class LocationProvider(private val context: Context) {

    private val fused = LocationServices.getFusedLocationProviderClient(context)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Debug builds only: a pretend location set from the computer, for testing what happens
     * when the user travels. See [com.example.newsly.DebugLocationReceiver].
     */
    @Volatile
    var debugOverride: UserLocation? = null

    /** Debug builds only: a pretend position for the Weather tab. */
    @Volatile
    var debugWeatherSpot: WeatherSpot? = null

    suspend fun currentLocation(): UserLocation {
        debugOverride?.let { return it }
        if (hasPermission()) {
            runCatching { fromDevice() }.getOrNull()?.let {
                remember(it)
                return it
            }
        }
        return fromRegion()
    }

    /**
     * For background work (the live headline), where Android usually won't give the app a fresh
     * position: try anyway, then fall back to the last place found while the app was open.
     * Only the place name is kept, never coordinates.
     */
    suspend fun placeForBackground(): UserLocation {
        debugOverride?.let { return it }
        if (hasPermission()) {
            runCatching { fromDevice() }.getOrNull()?.let {
                remember(it)
                return it
            }
        }
        return remembered() ?: fromRegion()
    }

    /** The country (and city, if known) without waiting for a location fix: for pages that only need the country. */
    fun quickPlace(): UserLocation = debugOverride ?: remembered() ?: fromRegion()

    private val prefs get() = context.getSharedPreferences("last_place", Context.MODE_PRIVATE)

    private fun remember(place: UserLocation) {
        prefs.edit()
            .putString("city", place.city)
            .putString("country_code", place.countryCode)
            .putString("country", place.countryName)
            .apply()
    }

    private fun remembered(): UserLocation? {
        val cc = prefs.getString("country_code", null) ?: return null
        return UserLocation(
            city = prefs.getString("city", null),
            countryCode = cc,
            countryName = prefs.getString("country", null) ?: countryName(cc),
            isApproximate = false,
        )
    }

    /**
     * Where to get the weather for: the device position rounded to two decimal places (about
     * 1 km, plenty for a forecast), or null without location permission or a fix.
     */
    suspend fun weatherSpot(): WeatherSpot? {
        debugWeatherSpot?.let { return it }
        if (!hasPermission()) return null
        val location = runCatching { deviceFix() }.getOrNull() ?: return null
        val name = if (Geocoder.isPresent()) {
            reverseGeocode(location.latitude, location.longitude)?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
                ?.replace(Regex("\\s+(District|Division)$"), "")
        } else null
        fun round(v: Double) = Math.round(v * 100) / 100.0
        return WeatherSpot(round(location.latitude), round(location.longitude), name)
    }

    // Low-power fix first (Wi-Fi/cell), then the last known position. Phones with network
    // location turned off get neither, so finish with one GPS fix; with coarse permission
    // Android still only hands the app an approximate position.
    @SuppressLint("MissingPermission") // Checked by hasPermission() before calling.
    private suspend fun deviceFix() =
        currentFix(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 6_000)
            ?: fused.lastLocation.await()
            ?: currentFix(Priority.PRIORITY_HIGH_ACCURACY, 12_000)

    private suspend fun fromDevice(): UserLocation? {
        val location = deviceFix() ?: return null

        if (!Geocoder.isPresent()) return null
        val address = reverseGeocode(location.latitude, location.longitude) ?: return null
        val cc = address.countryCode ?: return null
        return UserLocation(
            // Without a town name, fall back to the district or region, minus its administrative
            // suffix: "Gazipur District" reads (and searches) better as "Gazipur".
            city = (address.locality ?: address.subAdminArea ?: address.adminArea)
                ?.replace(Regex("\\s+(District|Division)$"), ""),
            countryCode = cc,
            countryName = address.countryName ?: countryName(cc),
            isApproximate = false,
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentFix(priority: Int, timeoutMs: Long) = withTimeoutOrNull(timeoutMs) {
        fused.getCurrentLocation(priority, CancellationTokenSource().token).await()
    }

    private suspend fun reverseGeocode(lat: Double, lng: Double): Address? {
        val geocoder = Geocoder(context, Locale.ENGLISH) // English names match English news queries.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        cont.resume(addresses.firstOrNull())
                    }

                    override fun onError(errorMessage: String?) {
                        cont.resume(null)
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(lat, lng, 1)?.firstOrNull() }.getOrNull()
            }
        }
    }

    private fun fromRegion(): UserLocation {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val cc = telephony?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: telephony?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
            ?: "US"
        return UserLocation(city = null, countryCode = cc.uppercase(), countryName = countryName(cc), isApproximate = true)
    }

    private fun countryName(cc: String): String =
        Locale("", cc.uppercase()).getDisplayCountry(Locale.ENGLISH).ifBlank { cc.uppercase() }
}
