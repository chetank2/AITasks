package com.localskills.app.engine.runtime

import javax.inject.Inject

/**
 * Thin adapter over an on-device text generation engine.
 *
 * The app intentionally keeps MediaPipe/LiteRT classes behind this boundary so
 * Play Feature Delivery can provide the model/runtime later without leaking
 * that dependency into the skill runner.
 */
interface LocalLlmEngine {
    val id: String
    val isReady: Boolean

    suspend fun generate(
        prompt: String,
        maxTokens: Int,
        timeoutMs: Long,
    ): LocalLlmGeneration
}

sealed interface LocalLlmGeneration {
    data class Text(val value: String) : LocalLlmGeneration
    data class Failure(val reason: String, val cause: Throwable? = null) : LocalLlmGeneration
}

/**
 * Compile-safe default until a concrete MediaPipe/LiteRT engine is bound.
 */
class UnavailableLocalLlmEngine @Inject constructor(
    private val modelRepository: ModelRepository,
) : LocalLlmEngine {
    override val id: String = "unavailable"
    override val isReady: Boolean
        get() = modelRepository.status() is ModelDownloadSnapshot.Installed

    override suspend fun generate(
        prompt: String,
        maxTokens: Int,
        timeoutMs: Long,
    ): LocalLlmGeneration = LocalLlmGeneration.Failure("Model is downloaded, but no inference engine is linked")
}
