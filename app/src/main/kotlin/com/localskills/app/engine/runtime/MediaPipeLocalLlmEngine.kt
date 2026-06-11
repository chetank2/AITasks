package com.localskills.app.engine.runtime

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@Singleton
class MediaPipeLocalLlmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelRepository: ModelRepository,
) : LocalLlmEngine {

    override val id: String = "mediapipe-llm"

    override val isReady: Boolean
        get() = modelRepository.status() is ModelDownloadSnapshot.Installed

    override suspend fun generate(
        prompt: String,
        maxTokens: Int,
        timeoutMs: Long,
    ): LocalLlmGeneration {
        val installed = modelRepository.status() as? ModelDownloadSnapshot.Installed
            ?: return LocalLlmGeneration.Failure("On-device model is not downloaded")

        return runCatching {
            withTimeout(timeoutMs) {
                withContext(Dispatchers.Default) {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(installed.path)
                        .setMaxTokens(maxTokens)
                        .setPreferredBackend(LlmInference.Backend.CPU)
                        .build()
                    LlmInference.createFromOptions(context, options).use { inference ->
                        inference.generateResponse(prompt)
                    }
                }
            }
        }.fold(
            onSuccess = { LocalLlmGeneration.Text(it) },
            onFailure = { LocalLlmGeneration.Failure(it.message ?: "Local model inference failed", it) },
        )
    }
}
