package app.crisis.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.crisis.R
import app.crisis.data.Settings
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { Settings(ctx) }
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { step++ }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        scope.launch {
            settings.setOnboardingDone(true)
            onDone()
        }
    }

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        when (step) {
            0 -> Welcome(onContinue = { step = 1 })
            1 -> SizeWarning(onContinue = { step = 2 })
            2 -> PermissionsIntro(
                onGrantLocation = { locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                onSkip = { step = 3 },
            )
            else -> NotificationsStep(
                askNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                onGrantNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        scope.launch { settings.setOnboardingDone(true); onDone() }
                    }
                },
                onSkip = {
                    scope.launch { settings.setOnboardingDone(true); onDone() }
                },
            )
        }
    }
}

@Composable
private fun Welcome(onContinue: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.onb_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.onb_welcome_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onContinue) { Text(stringResource(R.string.onb_get_started)) }
    }
}

@Composable
private fun SizeWarning(onContinue: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.onb_size_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.onb_size_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onContinue) { Text(stringResource(R.string.onb_continue)) }
    }
}

@Composable
private fun PermissionsIntro(onGrantLocation: () -> Unit, onSkip: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.onb_perms_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.onb_perms_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onGrantLocation) { Text(stringResource(R.string.onb_grant_location)) }
        OutlinedButton(onClick = onSkip) { Text(stringResource(R.string.onb_skip)) }
    }
}

@Composable
private fun NotificationsStep(
    askNotifications: Boolean,
    onGrantNotifications: () -> Unit,
    onSkip: () -> Unit,
) {
    if (!askNotifications) {
        // Below Android 13 there's no runtime POST_NOTIFICATIONS prompt — skip
        // straight to "done". Wrap the side-effect in a LaunchedEffect so it
        // doesn't fire during composition.
        LaunchedEffect(Unit) { onSkip() }
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.onb_notifications_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.onb_perms_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onGrantNotifications) {
            Text(stringResource(R.string.onb_grant_notifications))
        }
        OutlinedButton(onClick = onSkip) { Text(stringResource(R.string.onb_skip)) }
    }
}
