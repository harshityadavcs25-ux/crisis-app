package app.crisis

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.crisis.data.Settings
import app.crisis.feature.chat.AttachmentUtils
import app.crisis.ui.nav.CrisisNavHost
import app.crisis.ui.onboarding.OnboardingScreen
import app.crisis.ui.theme.CrisisTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val sharedAttachments = handleIncomingIntent(intent)
        setContent {
            CrisisTheme {
                val settings = remember { Settings(applicationContext) }
                val onboardingDone by settings.onboardingDone.collectAsState(initial = null)
                var dismissed by remember { mutableStateOf(false) }
                when {
                    onboardingDone == null -> Unit // initial Compose frame, show nothing
                    onboardingDone == false && !dismissed ->
                        OnboardingScreen(onDone = { dismissed = true })
                    else -> CrisisNavHost(initialShareUris = sharedAttachments)
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                uris ?: emptyList()
            }
            else -> emptyList()
        }.take(AttachmentUtils.MAX_ATTACHMENTS)
    }
}
