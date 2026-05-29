package app.crisis.feature.downloads

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.crisis.BuildConfig
import app.crisis.data.Storage
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

class DownloadsViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<DownloadsUiState> = _state.asStateFlow()

    init { observeWork(); refreshRegions() }

    private fun initialState(): DownloadsUiState {
        val modelFile = Storage.defaultModelFile(getApplication())
        return DownloadsUiState(
            modelStatus = if (modelFile.exists()) ModelStatus.Ready(modelFile.length())
                          else ModelStatus.Missing,
        )
    }

    fun startModelDownload(url: String = BuildConfig.DEFAULT_MODEL_URL,
                           sha256: String = BuildConfig.DEFAULT_MODEL_SHA256) {
        if (url.startsWith("https://example.invalid") || url.isBlank()) {
            _state.value = _state.value.copy(
                modelError = "No download URL configured. Use 'Pick .litertlm file' to sideload.",
            )
            return
        }
        // Bail early if there's clearly not enough room for the Gemma 4 E2B .litertlm (~2.4 GB).
        val freeBytes = Storage.freeBytes(getApplication())
        val MIN_REQUIRED = 2_800L * 1024 * 1024
        if (freeBytes < MIN_REQUIRED) {
            _state.value = _state.value.copy(
                modelError = "Not enough free space (have ${Storage.humanSize(freeBytes)}, need ~2.8 GB).",
            )
            return
        }
        val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(
                Data.Builder()
                    .putString(ModelDownloadWorker.KEY_URL, url)
                    .putString(ModelDownloadWorker.KEY_SHA256, sha256)
                    .build(),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(getApplication())
            .enqueueUniqueWork(ModelDownloadWorker.UNIQUE, ExistingWorkPolicy.KEEP, work)
        _state.value = _state.value.copy(modelStatus = ModelStatus.Downloading(0L, -1L))
    }

    fun cancelModelDownload() {
        WorkManager.getInstance(getApplication()).cancelUniqueWork(ModelDownloadWorker.UNIQUE)
        _state.value = _state.value.copy(modelStatus = ModelStatus.Missing)
    }

    fun deleteModel() {
        val f = Storage.defaultModelFile(getApplication())
        if (f.exists()) f.delete()
        _state.value = _state.value.copy(modelStatus = ModelStatus.Missing)
    }

    /** Sideload the model from a user-picked SAF Uri. Runs off the main thread. */
    fun importModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val dest = Storage.defaultModelFile(ctx)
            try {
                _state.value = _state.value.copy(modelStatus = ModelStatus.Downloading(0L, -1L))
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest, false).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                } ?: throw IllegalStateException("Could not open file")
                _state.value = _state.value.copy(
                    modelStatus = ModelStatus.Ready(dest.length()),
                    modelError = null,
                )
            } catch (e: Throwable) {
                if (dest.exists()) dest.delete()
                _state.value = _state.value.copy(
                    modelStatus = ModelStatus.Missing,
                    modelError = e.message ?: e.javaClass.simpleName,
                )
            }
        }
    }

    fun refreshRegions() {
        OfflineManager.getInstance(getApplication()).listOfflineRegions(object :
            OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val list = offlineRegions?.map { region ->
                    RegionRow(id = region.id, name = nameOf(region), bytes = 0L)
                } ?: emptyList()
                _state.value = _state.value.copy(regions = list)
                offlineRegions?.forEach { r ->
                    r.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            applyRegionStatus(r.id, status)
                        }
                        override fun onError(error: String?) { /* ignore */ }
                    })
                }
            }
            override fun onError(error: String) {
                _state.value = _state.value.copy(regionError = error)
            }
        })
    }

    /** Merge a status snapshot into the [RegionRow] with [regionId]. */
    private fun applyRegionStatus(regionId: Long, status: OfflineRegionStatus?) {
        if (status == null) return
        val updated = _state.value.regions.map { row ->
            if (row.id != regionId) row
            else row.copy(
                bytes = status.completedResourceSize,
                requiredTiles = status.requiredResourceCount,
                completedTiles = status.completedResourceCount,
                // Keep estimates if MapLibre doesn't report counts yet (0).
                estimatedTiles = row.estimatedTiles,
                estimatedBytes = row.estimatedBytes,
                isDownloading = !status.isComplete,
            )
        }
        _state.value = _state.value.copy(regions = updated)
    }

    /** Copy the offline raster style asset to app files/ and return a file:// URI. */
    private fun ensureOfflineStyleUri(ctx: Context): String {
        val outFile = File(ctx.filesDir, "offline-raster.json")
        if (!outFile.exists()) {
            ctx.assets.open("styles/offline-raster.json").use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
        return outFile.toURI().toString()
    }

    fun addRegion(
        name: String,
        bounds: LatLngBounds,
        minZoom: Double,
        maxZoom: Double,
        estimatedTiles: Long = 0L,
        estimatedBytes: Long = 0L,
    ) {
        val ctx = getApplication<Application>()
        // Use a local file URI for the raster-only style. MapLibre's OfflineManager
        // fails to parse asset:// URLs ("Unable to parse resourceUrl") on some builds,
        // so we copy the asset to app storage and reference it via file://.
        val styleUri = ensureOfflineStyleUri(ctx)
        val def = OfflineTilePyramidRegionDefinition(
            styleUri,
            bounds,
            minZoom,
            maxZoom,
            ctx.resources.displayMetrics.density,
        )
        val metadata = name.toByteArray(Charsets.UTF_8)
        DownloadService.start(ctx, "Downloading region: $name")
        OfflineManager.getInstance(ctx).createOfflineRegion(def, metadata,
            object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    // Add an immediate row so the UI shows "Downloading…" before any
                    // status callback fires.
                    val seedRow = RegionRow(
                        id = offlineRegion.id,
                        name = name,
                        bytes = 0L,
                        requiredTiles = 0L,
                        completedTiles = 0L,
                        estimatedTiles = estimatedTiles,
                        estimatedBytes = estimatedBytes,
                        isDownloading = true,
                    )
                    _state.value = _state.value.copy(
                        regions = _state.value.regions + seedRow,
                    )
                    offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                        override fun onStatusChanged(status: OfflineRegionStatus) {
                            // Push every progress tick into the row so the bar moves.
                            applyRegionStatus(offlineRegion.id, status)
                            if (status.isComplete) {
                                DownloadService.stop(ctx)
                                refreshRegions()
                            }
                        }
                        override fun onError(error: OfflineRegionError) {
                            DownloadService.stop(ctx)
                            _state.value = _state.value.copy(regionError = error.message)
                        }
                        override fun mapboxTileCountLimitExceeded(limit: Long) {
                            DownloadService.stop(ctx)
                            _state.value = _state.value.copy(
                                regionError = "Tile count limit exceeded ($limit)",
                            )
                        }
                    })
                }
                override fun onError(error: String) {
                    DownloadService.stop(ctx)
                    _state.value = _state.value.copy(regionError = error)
                }
            },
        )
    }

    fun deleteRegion(id: Long) {
        OfflineManager.getInstance(getApplication()).listOfflineRegions(object :
            OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions?.firstOrNull { it.id == id }?.delete(object :
                    OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() { refreshRegions() }
                    override fun onError(error: String) {
                        _state.value = _state.value.copy(regionError = error)
                    }
                })
            }
            override fun onError(error: String) {
                _state.value = _state.value.copy(regionError = error)
            }
        })
    }

    private fun nameOf(region: OfflineRegion): String =
        runCatching { String(region.metadata, Charsets.UTF_8) }.getOrDefault("Region #${region.id}")

    private fun observeWork() {
        WorkManager.getInstance(getApplication())
            .getWorkInfosForUniqueWorkLiveData(ModelDownloadWorker.UNIQUE)
            .observeForever { infos ->
                val info = infos?.firstOrNull() ?: return@observeForever
                _state.value = when (info.state) {
                    WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED -> {
                        val downloaded = info.progress.getLong(ModelDownloadWorker.KEY_BYTES_DOWNLOADED, 0L)
                        val total = info.progress.getLong(ModelDownloadWorker.KEY_BYTES_TOTAL, -1L)
                        _state.value.copy(modelStatus = ModelStatus.Downloading(downloaded, total))
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val f = Storage.defaultModelFile(getApplication())
                        _state.value.copy(
                            modelStatus = if (f.exists()) ModelStatus.Ready(f.length())
                                          else ModelStatus.Missing,
                            modelError = null,
                        )
                    }
                    WorkInfo.State.FAILED ->
                        _state.value.copy(
                            modelStatus = ModelStatus.Missing,
                            modelError = info.outputData.getString(ModelDownloadWorker.KEY_ERROR)
                                ?: "Download failed",
                        )
                    WorkInfo.State.CANCELLED, WorkInfo.State.BLOCKED ->
                        _state.value.copy(modelStatus = ModelStatus.Missing)
                }
            }
    }
}

sealed class ModelStatus {
    object Missing : ModelStatus()
    data class Downloading(val bytesDownloaded: Long, val bytesTotal: Long) : ModelStatus()
    data class Ready(val sizeBytes: Long) : ModelStatus()
}

data class RegionRow(
    val id: Long,
    val name: String,
    val bytes: Long,
    val requiredTiles: Long = 0L,
    val completedTiles: Long = 0L,
    val estimatedTiles: Long = 0L,
    val estimatedBytes: Long = 0L,
    val isDownloading: Boolean = false,
)

data class DownloadsUiState(
    val modelStatus: ModelStatus = ModelStatus.Missing,
    val modelError: String? = null,
    val regions: List<RegionRow> = emptyList(),
    val regionError: String? = null,
)
