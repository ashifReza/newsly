package com.example.newsly.ui.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.newsly.NewsApplication
import com.example.newsly.data.weather.WeatherReport
import com.example.newsly.data.weather.WeatherRepository
import com.example.newsly.location.LocationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface WeatherState {
    data object Loading : WeatherState
    /** No location permission yet. */
    data object NeedsLocation : WeatherState
    data class Error(val message: String) : WeatherState
    data class Ready(val report: WeatherReport) : WeatherState
}

data class WeatherUiState(val state: WeatherState = WeatherState.Loading, val refreshing: Boolean = false)

class WeatherViewModel(
    private val repository: WeatherRepository,
    private val locationProvider: LocationProvider,
) : ViewModel() {
    private val _ui = MutableStateFlow(
        WeatherUiState(repository.lastReport()?.let { WeatherState.Ready(it) } ?: WeatherState.Loading)
    )
    val ui: StateFlow<WeatherUiState> = _ui.asStateFlow()
    private var job: Job? = null

    init {
        load()
    }

    /** Pull to refresh. */
    fun refresh() = load(force = true)

    /** When the tab is shown again, or permission was just granted. */
    fun refreshIfStale() {
        val current = _ui.value.state
        if (current is WeatherState.Ready && current.report.isFresh()) return
        load()
    }

    private fun load(force: Boolean = false) {
        if (job?.isActive == true && !force) return
        job?.cancel()
        if (!locationProvider.hasPermission()) {
            _ui.value = WeatherUiState(WeatherState.NeedsLocation)
            return
        }
        val hasReport = _ui.value.state is WeatherState.Ready
        _ui.update { if (hasReport) it.copy(refreshing = true) else WeatherUiState(WeatherState.Loading) }
        job = viewModelScope.launch {
            val spot = locationProvider.weatherSpot()
            if (spot == null) {
                if (!hasReport) _ui.value = WeatherUiState(WeatherState.Error("Couldn't find where you are. Check that location is turned on, then try again."))
                else _ui.update { it.copy(refreshing = false) }
                return@launch
            }
            runCatching { repository.report(spot, forceRefresh = force) }
                .onSuccess { _ui.value = WeatherUiState(WeatherState.Ready(it)) }
                .onFailure {
                    if (!hasReport) _ui.value = WeatherUiState(WeatherState.Error("Couldn't load the weather. Check your connection and try again."))
                    else _ui.update { s -> s.copy(refreshing = false) }
                }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as NewsApplication).container
                WeatherViewModel(container.weatherRepository, container.locationProvider)
            }
        }
    }
}
