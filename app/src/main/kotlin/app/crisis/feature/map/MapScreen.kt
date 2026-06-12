package app.crisis.feature.map

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.crisis.R
import app.crisis.data.Storage
import app.crisis.feature.downloads.DownloadsViewModel
import kotlinx.coroutines.delay
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

@Composable
fun MapScreen(
    viewModel: MapViewModel = viewModel(),
    downloadsViewModel: DownloadsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val styleUri = remember(context) { Storage.ensureOfflineStyleUri(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.onPermissionResult(granted) }

    if (!state.hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.map_permission_needed),
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(
                modifier = Modifier.padding(top = 16.dp),
                onClick = { permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
            ) { Text(stringResource(R.string.onb_grant_location)) }
        }
        return
    }

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val mapView = remember { MapView(context) }
    var pickerOpen by remember { mutableStateOf(false) }
    var prefilledBounds by remember { mutableStateOf<LatLngBounds?>(null) }
    var prefilledName by remember { mutableStateOf("My region") }

    // Search state
    var searchQuery by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<GeoSuggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 3) {
            suggestions = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(450) // debounce — Nominatim asks for ≤1 req/sec
        suggestions = Geocoder.search(q)
        searching = false
    }

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        mapView.onStart()
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(state.lastLocation) {
        val loc = state.lastLocation ?: return@LaunchedEffect
        map?.let { m ->
            if (m.cameraPosition.zoom < 4.0) {
                m.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder()
                            .target(LatLng(loc.latitude, loc.longitude))
                            .zoom(13.0)
                            .build(),
                    ),
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
            update = { v ->
                if (map == null) {
                    v.getMapAsync { libreMap ->
                        map = libreMap
                        libreMap.setStyle(Style.Builder().fromUri(styleUri)) { style ->
                            enableLocationLayer(libreMap, style, context, state.hasPermission)
                        }
                    }
                }
            },
        )

        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.padding(8.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.map_search_hint)) },
                    )
                    if (searching) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(8.dp),
                            strokeWidth = 2.dp,
                        )
                    } else if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            searchQuery = ""
                            suggestions = emptyList()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.map_search_clear),
                            )
                        }
                    }
                }
            }
            if (suggestions.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(max = 280.dp),
                    elevation = CardDefaults.cardElevation(4.dp),
                ) {
                    Column {
                        suggestions.forEach { s ->
                            val sw = LatLng(s.boxSouth, s.boxWest)
                            val ne = LatLng(s.boxNorth, s.boxEast)
                            val bb = LatLngBounds.Builder().include(sw).include(ne).build()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = s.displayName,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            map?.animateCamera(
                                                CameraUpdateFactory.newLatLngBounds(bb, 80),
                                            )
                                            searchQuery = ""
                                            suggestions = emptyList()
                                        }
                                        .padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                IconButton(onClick = {
                                    // Open download picker prefilled with this place's bounds.
                                    prefilledBounds = bb
                                    prefilledName = s.displayName.substringBefore(',').trim()
                                        .ifBlank { "Region" }
                                    pickerOpen = true
                                    searchQuery = ""
                                    suggestions = emptyList()
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = stringResource(R.string.map_search_download),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            FloatingActionButton(onClick = { pickerOpen = true }) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.downloads_regions_add),
                )
            }
            FloatingActionButton(onClick = {
                val loc = state.lastLocation ?: return@FloatingActionButton
                map?.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder()
                            .target(LatLng(loc.latitude, loc.longitude))
                            .zoom(15.0)
                            .build(),
                    ),
                )
            }) {
                Icon(
                    imageVector = Icons.Default.MyLocation,
                    contentDescription = stringResource(R.string.map_recenter),
                )
            }
        }

        if (state.lastLocation == null) {
            Text(
                text = stringResource(R.string.map_no_location),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }

    if (pickerOpen) {
        // Prefer the search-result bounds when present; otherwise fall back to whatever
        // the map camera is currently showing.
        val bounds = prefilledBounds ?: map?.projection?.visibleRegion?.latLngBounds
        if (bounds == null) {
            pickerOpen = false
            prefilledBounds = null
        } else {
            RegionPickerDialog(
                bounds = bounds,
                initialName = prefilledName,
                onConfirm = { name, minZoom, maxZoom ->
                    downloadsViewModel.addRegion(name, bounds, minZoom, maxZoom)
                    pickerOpen = false
                    prefilledBounds = null
                    prefilledName = "My region"
                },
                onCancel = {
                    pickerOpen = false
                    prefilledBounds = null
                    prefilledName = "My region"
                },
            )
        }
    }
}

@Composable
private fun RegionPickerDialog(
    bounds: LatLngBounds,
    initialName: String = "My region",
    onConfirm: (name: String, minZoom: Double, maxZoom: Double) -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var minZoom by remember { mutableFloatStateOf(0f) }
    var maxZoom by remember { mutableFloatStateOf(10f) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.downloads_regions_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Name") },
                )
                Text("Bounds: ${bounds.latitudeNorth.format4()}, ${bounds.longitudeEast.format4()} → ${bounds.latitudeSouth.format4()}, ${bounds.longitudeWest.format4()}",
                    style = MaterialTheme.typography.bodySmall)
                Row {
                    Text("Min zoom", modifier = Modifier.weight(1f))
                    Text("%.0f".format(minZoom))
                }
                Slider(value = minZoom, onValueChange = { minZoom = it }, valueRange = 0f..14f)
                Row {
                    Text("Max zoom", modifier = Modifier.weight(1f))
                    Text("%.0f".format(maxZoom))
                }
                Slider(
                    value = maxZoom,
                    onValueChange = { maxZoom = it.coerceAtLeast(minZoom) },
                    valueRange = 1f..14f,
                )
                if (maxZoom >= 12f) {
                    Text(
                        "Heads up: zoom ${maxZoom.toInt()} can be 100+ MB and slow to download.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(name.ifBlank { "My region" }, minZoom.toDouble(), maxZoom.toDouble())
            }) { Text("Download") }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}

private fun Double.format4(): String = "%.4f".format(this)

private fun LatLng.equalsTo(other: LatLng, tolDeg: Double): Boolean =
    kotlin.math.abs(latitude - other.latitude) < tolDeg &&
        kotlin.math.abs(longitude - other.longitude) < tolDeg

@Suppress("MissingPermission")
private fun enableLocationLayer(
    map: MapLibreMap,
    style: Style,
    context: android.content.Context,
    hasPermission: Boolean,
) {
    if (!hasPermission) return
    val component = map.locationComponent
    component.activateLocationComponent(
        LocationComponentActivationOptions.builder(context, style).build(),
    )
    component.isLocationComponentEnabled = true
    component.cameraMode = CameraMode.NONE
    component.renderMode = RenderMode.COMPASS
}
