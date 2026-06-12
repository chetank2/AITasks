package com.localskills.app.ui.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.localskills.app.engine.runtime.ModelDownloadProgress
import com.localskills.app.engine.runtime.ModelDownloadSnapshot
import com.localskills.app.engine.runtime.ModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val Context.settingsDataStore by preferencesDataStore(name = "local_skills_settings")

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelRepository: ModelRepository,
) : ViewModel() {

    private val transientState = MutableStateFlow(ModelTransientState())

    val state: StateFlow<SettingsUiState> = combine(
        context.settingsDataStore.data
        .map { prefs ->
            val status = prefs[MODEL_STATUS_KEY]
                ?.let(::modelPackStatusOrNull)
                ?: ModelPackStatus.NotInstalled
            status
        },
        transientState,
    ) { storedStatus, transient ->
        val snapshot = modelRepository.status()
        val installed = snapshot as? ModelDownloadSnapshot.Installed
        val status = when {
            transient.downloading -> ModelPackStatus.Downloading
            installed != null -> ModelPackStatus.Installed
            else -> storedStatus.takeIf { it != ModelPackStatus.Installed } ?: ModelPackStatus.NotInstalled
        }
            SettingsUiState(
                modelPackStatus = status,
                modelDisplayName = modelRepository.modelDisplayName,
                modelUrl = modelRepository.modelUrl,
                expectedModelSizeBytes = modelRepository.modelSizeBytes,
                modelPath = installed?.path,
                modelSizeBytes = installed?.sizeBytes,
                progress = transient.progress,
            error = transient.error,
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(),
        )

    fun downloadModelPack() {
        if (state.value.modelPackStatus == ModelPackStatus.Downloading) return
        viewModelScope.launch {
            setStatus(ModelPackStatus.Downloading)
            transientState.value = ModelTransientState(downloading = true)
            runCatching {
                modelRepository.download { progress ->
                    transientState.value = ModelTransientState(
                        downloading = true,
                        progress = progress,
                    )
                }
            }.onSuccess {
                setStatus(ModelPackStatus.Installed)
                transientState.value = ModelTransientState()
            }.onFailure { error ->
                setStatus(ModelPackStatus.NotInstalled)
                transientState.value = ModelTransientState(error = error.message ?: "Model download failed")
            }
        }
    }

    fun removeModelPack() {
        viewModelScope.launch {
            modelRepository.remove()
            transientState.value = ModelTransientState()
            setStatus(ModelPackStatus.NotInstalled)
        }
    }

    private suspend fun setStatus(status: ModelPackStatus) {
        context.settingsDataStore.edit { prefs ->
            prefs[MODEL_STATUS_KEY] = status.name
        }
    }

    companion object {
        private val MODEL_STATUS_KEY = stringPreferencesKey("model_pack_status")
    }
}

data class SettingsUiState(
    val modelPackStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val modelDisplayName: String = "",
    val modelUrl: String = "",
    val expectedModelSizeBytes: Long = 0L,
    val modelPath: String? = null,
    val modelSizeBytes: Long? = null,
    val progress: ModelDownloadProgress? = null,
    val error: String? = null,
)

private data class ModelTransientState(
    val downloading: Boolean = false,
    val progress: ModelDownloadProgress? = null,
    val error: String? = null,
)

enum class ModelPackStatus {
    NotInstalled,
    Downloading,
    Installed,
}

private fun modelPackStatusOrNull(name: String): ModelPackStatus? =
    runCatching { ModelPackStatus.valueOf(name) }.getOrNull()
