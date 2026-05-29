package app.crisis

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
import app.crisis.ui.nav.CrisisNavHost
import app.crisis.ui.onboarding.OnboardingScreen
import app.crisis.ui.theme.CrisisTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CrisisTheme {
                val settings = remember { Settings(applicationContext) }
                val onboardingDone by settings.onboardingDone.collectAsState(initial = null)
                var dismissed by remember { mutableStateOf(false) }
                when {
                    onboardingDone == null -> Unit // initial Compose frame, show nothing
                    onboardingDone == false && !dismissed ->
                        OnboardingScreen(onDone = { dismissed = true })
                    else -> CrisisNavHost()
                }
            }
        }
    }
}
