package app.crisis.feature.downloads

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.crisis.R
import app.crisis.data.Storage
import app.crisis.feature.map.GeoSuggestion
import app.crisis.feature.map.Geocoder
import kotlinx.coroutines.delay
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds

@Composable
fun DownloadsScreen(viewModel: DownloadsViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importModel(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.downloads_size_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ModelCard(
            status = state.modelStatus,
            error = state.modelError,
            onDownload = { viewModel.startModelDownload() },
            onCancel = { viewModel.cancelModelDownload() },
            onPickFile = { pickFile.launch(arrayOf("*/*")) },
            onDelete = { viewModel.deleteModel() },
        )

        OfflineMapsSection(
            regions = state.regions,
            onDownload = { name, bounds, minZoom, maxZoom, estTiles, estBytes, type, code, parentCode ->
                viewModel.addRegion(name, bounds, minZoom, maxZoom, estTiles, estBytes, type, code, parentCode)
            },
            onDelete = { id -> viewModel.deleteRegion(id) },
        )

        state.regionError?.let { msg ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Text("Region error: $msg", modifier = Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
private fun ModelCard(
    status: ModelStatus,
    error: String?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onPickFile: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.downloads_model_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            when (status) {
                is ModelStatus.Missing -> {
                    Text(stringResource(R.string.downloads_model_status_missing))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onDownload) {
                            Text(stringResource(R.string.downloads_model_download))
                        }
                        OutlinedButton(onClick = onPickFile) {
                            Text(stringResource(R.string.downloads_model_sideload))
                        }
                    }
                }
                is ModelStatus.Downloading -> {
                    val downloaded = status.bytesDownloaded
                    val total = status.bytesTotal
                    if (total > 0L) {
                        val pct = (downloaded.toFloat() / total).coerceIn(0f, 1f)
                        Text(
                            "${stringResource(R.string.downloads_model_status_downloading)}  " +
                                "${Storage.humanSize(downloaded)} / ${Storage.humanSize(total)}  " +
                                "(${(pct * 100).toInt()}%)",
                        )
                        LinearProgressIndicator(
                            progress = { pct },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        // No total reported yet (chunked or not started) — indeterminate bar.
                        Text(
                            if (downloaded > 0L)
                                "${stringResource(R.string.downloads_model_status_downloading)}  ${Storage.humanSize(downloaded)}"
                            else stringResource(R.string.downloads_model_status_downloading),
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                is ModelStatus.Ready -> {
                    Text("${stringResource(R.string.downloads_model_status_ready)} · ${Storage.humanSize(status.sizeBytes)}")
                    OutlinedButton(onClick = onDelete) {
                        Text(stringResource(R.string.downloads_model_delete))
                    }
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OfflineMapsSection(
    regions: List<RegionRow>,
    onDownload: (
        name: String,
        bounds: LatLngBounds,
        minZoom: Double,
        maxZoom: Double,
        estimatedTiles: Long,
        estimatedBytes: Long,
        type: String,
        code: String?,
        parentCode: String?,
    ) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<GeoSuggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    val expandedStates = remember { mutableStateMapOf<String, Boolean>() }

    val countryMatches = remember(query) {
        if (query.length >= 2) {
            CountryCatalog.search(context, query)
        } else {
            emptyList()
        }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 3) {
            suggestions = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(600)
        suggestions = Geocoder.search(q)
        searching = false
    }

    Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.downloads_offline_maps_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.downloads_offline_maps_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.downloads_offline_maps_hint)) },
                )
                if (searching) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(start = 8.dp),
                        strokeWidth = 2.dp,
                    )
                } else if (query.isNotEmpty()) {
                    IconButton(onClick = { query = ""; suggestions = emptyList() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.downloads_offline_maps_clear),
                        )
                    }
                }
            }

            if (query.isNotEmpty()) {
                val hasCountries = countryMatches.isNotEmpty()
                val hasCities = suggestions.isNotEmpty()

                if (hasCountries || hasCities) {
                    Column(
                        modifier = Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasCountries) {
                            Text(
                                stringResource(R.string.downloads_maps_countries_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                            countryMatches.forEach { country ->
                                val maxZ = 10
                                val est = TileEstimator.estimate(
                                    north = country.north, south = country.south,
                                    east = country.east, west = country.west,
                                    maxZoom = maxZ,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val sw = LatLng(country.south, country.west)
                                            val ne = LatLng(country.north, country.east)
                                            val bb = LatLngBounds.Builder().include(sw).include(ne).build()
                                            onDownload(
                                                country.name,
                                                bb,
                                                0.0,
                                                maxZ.toDouble(),
                                                est.tileCount,
                                                est.bytes,
                                                "country",
                                                country.code,
                                                null
                                            )
                                            query = ""
                                            suggestions = emptyList()
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        getFlagEmoji(country.code),
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            country.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "≈ ${Storage.humanSize(est.bytes)} · zoom 0-$maxZ · ${est.tileCount} tiles",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = stringResource(R.string.downloads_offline_maps_download),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (hasCities) {
                            Text(
                                stringResource(R.string.downloads_maps_cities_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                            suggestions.forEach { s ->
                                val parentCountry = regions.firstOrNull { r ->
                                    r.type == "country" && r.code != null && run {
                                        val c = CountryCatalog.getByCode(context, r.code)
                                        if (c != null) {
                                            s.lat in c.south..c.north && s.lon in c.west..c.east
                                        } else false
                                    }
                                }

                                val isWithinCountry = parentCountry != null
                                val minZ = if (isWithinCountry) 11.0 else 0.0
                                val maxZ = if (isWithinCountry) 16 else TileEstimator.pickMaxZoom(
                                    north = s.boxNorth, south = s.boxSouth,
                                    east = s.boxEast, west = s.boxWest,
                                )
                                val est = TileEstimator.estimate(
                                    north = s.boxNorth, south = s.boxSouth,
                                    east = s.boxEast, west = s.boxWest,
                                    maxZoom = maxZ,
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val sw = LatLng(s.boxSouth, s.boxWest)
                                            val ne = LatLng(s.boxNorth, s.boxEast)
                                            val bb = LatLngBounds.Builder().include(sw).include(ne).build()
                                            val name = s.displayName.substringBefore(',').trim().ifBlank { "City" }
                                            onDownload(
                                                name,
                                                bb,
                                                minZ,
                                                maxZ.toDouble(),
                                                est.tileCount,
                                                est.bytes,
                                                if (isWithinCountry) "city" else "custom",
                                                null,
                                                parentCountry?.code
                                            )
                                            query = ""
                                            suggestions = emptyList()
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            s.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        val detailText = if (isWithinCountry) {
                                            "Street-level inside ${parentCountry.name} · ≈ ${Storage.humanSize(est.bytes)} · zoom 11-$maxZ"
                                        } else {
                                            "≈ ${Storage.humanSize(est.bytes)} · zoom 0-$maxZ"
                                        }
                                        Text(
                                            detailText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isWithinCountry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (isWithinCountry) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = stringResource(R.string.downloads_offline_maps_download),
                                    )
                                }
                            }
                        }
                    }
                } else if (query.length in 1 until 3) {
                    Text(
                        stringResource(R.string.downloads_offline_maps_too_short),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (query.length >= 3 && !searching) {
                    Text(
                        stringResource(R.string.downloads_offline_maps_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (regions.isNotEmpty()) {
                Text(
                    stringResource(R.string.downloads_offline_maps_existing),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp)
                )

                val countries = regions.filter { it.type == "country" }
                val citiesByParent = regions.filter { it.type == "city" }.groupBy { it.parentCode }
                val customRegions = regions.filter { it.type == "custom" }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    countries.forEach { country ->
                        val code = country.code ?: ""
                        val nestedCities = citiesByParent[code] ?: emptyList()
                        val isExpanded = expandedStates[code] ?: true

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (nestedCities.isNotEmpty()) {
                                        expandedStates[code] = !isExpanded
                                    }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    getFlagEmoji(code),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            country.name,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        if (nestedCities.isNotEmpty()) {
                                            IconButton(
                                                onClick = { expandedStates[code] = !isExpanded },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    val statusLine = getStatusText(country)
                                    Text(
                                        "$statusLine · Overview (0-10)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onDelete(country.id) }) {
                                    Text(stringResource(R.string.downloads_regions_delete))
                                }
                            }
                            if (country.isDownloading) {
                                DownloadingProgressBar(country)
                            }

                            if (nestedCities.isNotEmpty()) {
                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier.padding(start = 24.dp, top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        nestedCities.forEach { city ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    "└─ ",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        city.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    val statusLine = getStatusText(city)
                                                    Text(
                                                        "$statusLine · Street Level (11-16)",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                TextButton(onClick = { onDelete(city.id) }) {
                                                    Text(stringResource(R.string.downloads_regions_delete), style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                            if (city.isDownloading) {
                                                DownloadingProgressBar(city, modifier = Modifier.padding(start = 28.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    customRegions.forEach { region ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 12.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        region.name,
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    val statusLine = getStatusText(region)
                                    Text(
                                        statusLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onDelete(region.id) }) {
                                    Text(stringResource(R.string.downloads_regions_delete))
                                }
                            }
                            if (region.isDownloading) {
                                DownloadingProgressBar(region)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadingProgressBar(row: RegionRow, modifier: Modifier = Modifier) {
    val denom = when {
        row.requiredTiles > 0L -> row.requiredTiles
        row.estimatedTiles > 0L -> row.estimatedTiles
        else -> 0L
    }
    if (denom > 0L) {
        val pct = (row.completedTiles.toFloat() / denom).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { pct },
            modifier = modifier.fillMaxWidth().padding(top = 4.dp),
        )
    } else {
        LinearProgressIndicator(
            modifier = modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

private fun getStatusText(row: RegionRow): String {
    return when {
        row.isDownloading && row.requiredTiles > 0L -> {
            val done = row.completedTiles
            val total = row.requiredTiles
            val pct = (done.toFloat() / total).coerceIn(0f, 1f)
            "Downloading · ${(pct * 100).toInt()}% · $done/$total tiles · ${Storage.humanSize(row.bytes)}"
        }
        row.isDownloading && row.estimatedTiles > 0L -> {
            val done = row.completedTiles
            val total = row.estimatedTiles
            val pct = (done.toFloat() / total).coerceIn(0f, 1f)
            "Downloading · ${(pct * 100).toInt()}% · $done/$total tiles · ${Storage.humanSize(row.bytes)}"
        }
        row.isDownloading -> "Downloading · ${Storage.humanSize(row.bytes)}"
        else -> Storage.humanSize(row.bytes)
    }
}

private fun getFlagEmoji(countryCode: String): String {
    if (countryCode.length != 2) return "🗺️"
    val firstChar = Character.codePointAt(countryCode.uppercase(), 0) - 0x41 + 0x1F1E6
    val secondChar = Character.codePointAt(countryCode.uppercase(), 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
}
