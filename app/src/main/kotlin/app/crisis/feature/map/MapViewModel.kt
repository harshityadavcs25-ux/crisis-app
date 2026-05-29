package app.crisis.feature.map

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class MapViewModel(app: Application) : AndroidViewModel(app) {

    private val provider = LocationProvider(app)

    private val _state = MutableStateFlow(MapUiState(hasPermission = provider.hasFinePermission()))
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    init { startStream() }

    fun onPermissionResult(granted: Boolean) {
        _state.value = _state.value.copy(hasPermission = granted)
        if (granted) startStream()
    }

    private fun startStream() {
        if (!provider.hasFinePermission()) return
        provider.locations()
            .catch { /* ignore — stream restarts when permission re-granted */ }
            .onEach { loc -> _state.value = _state.value.copy(lastLocation = loc) }
            .launchIn(viewModelScope)
    }
}

data class MapUiState(
    val hasPermission: Boolean = false,
    val lastLocation: Location? = null,
)
