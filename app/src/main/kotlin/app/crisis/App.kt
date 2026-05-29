package app.crisis

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.content.getSystemService
import app.crisis.feature.chat.LlmRuntime
import org.maplibre.android.MapLibre

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        // MapLibre Native must be initialized before any MapView is inflated.
        // No API key is required for the public OSM-based demo style we use.
        MapLibre.getInstance(this)

        // Warm up the LLM holder so it can lazily load when a model is picked.
        LlmRuntime.init(this)

        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService<NotificationManager>() ?: return
        val channel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            getString(R.string.notif_channel_downloads),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Map region and model downloads"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
    }
}
