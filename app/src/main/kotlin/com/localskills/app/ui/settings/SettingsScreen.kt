package com.localskills.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ModelPackCard(
                state = state,
                status = state.modelPackStatus,
                onDownload = viewModel::downloadModelPack,
                onRemove = viewModel::removeModelPack,
            )
        }
    }
}

@Composable
private fun ModelPackCard(
    state: SettingsUiState,
    status: ModelPackStatus,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Local LLM model", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${state.modelDisplayName.ifBlank { "Qwen 2.5 0.5B Instruct" }} MediaPipe model pack",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.bodySmall,
                color = when (status) {
                    ModelPackStatus.Installed -> MaterialTheme.colorScheme.primary
                    ModelPackStatus.Downloading -> MaterialTheme.colorScheme.secondary
                    ModelPackStatus.NotInstalled -> MaterialTheme.colorScheme.error
                },
            )
            Text(
                text = "The extractor now prefers a bound on-device runtime and falls back locally until the model pack is connected.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = state.modelUrl,
                style = MaterialTheme.typography.bodySmall,
            )
            state.modelPath?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.progress?.let { progress ->
                Text(
                    text = progress.label,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.error?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onDownload,
                    enabled = status != ModelPackStatus.Downloading,
                    modifier = Modifier.weight(1f),
                ) {
                    if (status == ModelPackStatus.Downloading) {
                        CircularProgressIndicator(modifier = Modifier.height(16.dp))
                    } else {
                        Text(
                            if (status == ModelPackStatus.Installed) {
                                "Download again"
                            } else {
                                "Download model (~${state.expectedModelSizeBytes.toMbLabel()})"
                            }
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRemove,
                    enabled = status == ModelPackStatus.Installed,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Remove")
                }
            }
        }
    }
}

private val ModelPackStatus.label: String
    get() = when (this) {
        ModelPackStatus.NotInstalled -> "Not downloaded"
        ModelPackStatus.Downloading -> "Downloading..."
        ModelPackStatus.Installed -> "Downloaded"
    }

private val com.localskills.app.engine.runtime.ModelDownloadProgress.label: String
    get() {
        val downloadedMb = downloadedBytes / (1024 * 1024)
        val total = totalBytes
        return if (total != null) {
            val totalMb = total / (1024 * 1024)
            "$downloadedMb MB / $totalMb MB"
        } else {
            "$downloadedMb MB downloaded"
        }
    }

private fun Long.toMbLabel(): String {
    if (this <= 0L) return "547 MB"
    val mb = this / (1024L * 1024L)
    return "$mb MB"
}
