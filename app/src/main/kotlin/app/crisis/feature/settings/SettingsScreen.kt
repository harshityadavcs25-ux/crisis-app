package app.crisis.feature.settings

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.crisis.R
import app.crisis.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)

    val powerSaver: StateFlow<Boolean> get() = _powerSaver
    val temperature: StateFlow<Float> get() = _temperature
    val topK: StateFlow<Int> get() = _topK
    val topP: StateFlow<Float> get() = _topP

    private val _powerSaver = MutableStateFlow(false)
    private val _temperature = MutableStateFlow(0.6f)
    private val _topK = MutableStateFlow(40)
    private val _topP = MutableStateFlow(0.95f)

    init {
        viewModelScope.launch {
            settings.powerSaver.collect { _powerSaver.value = it }
        }
        viewModelScope.launch { settings.temperature.collect { _temperature.value = it } }
        viewModelScope.launch { settings.topK.collect { _topK.value = it } }
        viewModelScope.launch { settings.topP.collect { _topP.value = it } }
    }

    fun setPowerSaver(v: Boolean) { viewModelScope.launch { settings.setPowerSaver(v) } }
    fun setTemperature(v: Float) { viewModelScope.launch { settings.setTemperature(v) } }
    fun setTopK(v: Int) { viewModelScope.launch { settings.setTopK(v) } }
    fun setTopP(v: Float) { viewModelScope.launch { settings.setTopP(v) } }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val powerSaver by viewModel.powerSaver.collectAsState()
    val temperature by viewModel.temperature.collectAsState()
    val topK by viewModel.topK.collectAsState()
    val topP by viewModel.topP.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(elevation = CardDefaults.cardElevation(2.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionTitle(stringResource(R.string.settings_appearance))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_power_save), modifier = Modifier.weight(1f))
                    Switch(checked = powerSaver, onCheckedChange = viewModel::setPowerSaver)
                }
            }
        }

        Card(elevation = CardDefaults.cardElevation(2.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionTitle(stringResource(R.string.settings_llm))
                LabeledSlider(
                    label = stringResource(R.string.settings_temperature),
                    value = temperature,
                    valueDisplay = "%.2f".format(temperature),
                    valueRange = 0.0f..1.5f,
                    onChange = viewModel::setTemperature,
                )
                LabeledSlider(
                    label = stringResource(R.string.settings_top_k),
                    value = topK.toFloat(),
                    valueDisplay = topK.toString(),
                    valueRange = 1f..100f,
                    onChange = { viewModel.setTopK(it.toInt()) },
                )
                LabeledSlider(
                    label = stringResource(R.string.settings_top_p),
                    value = topP,
                    valueDisplay = "%.2f".format(topP),
                    valueRange = 0.05f..1f,
                    onChange = viewModel::setTopP,
                )
            }
        }

        Card(elevation = CardDefaults.cardElevation(2.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.settings_about))
                Text(stringResource(R.string.settings_about_body),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    valueDisplay: String,
    valueRange: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, modifier = Modifier.weight(1f))
            Text(valueDisplay, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = valueRange)
    }
}
