package com.localskills.app.di

import com.localskills.app.engine.runtime.EchoRuntime
import com.localskills.app.engine.runtime.ExtractorRuntime
import com.localskills.app.engine.runtime.LocalFirstExtractorRuntime
import com.localskills.app.engine.runtime.LocalLlmEngine
import com.localskills.app.engine.runtime.MediaPipeLocalLlmEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineModule {

    /**
     * Prefers a bound on-device LLM engine and falls back to [EchoRuntime]
     * until the model pack/runtime is installed.
     */
    @Binds
    @Singleton
    abstract fun bindExtractorRuntime(impl: LocalFirstExtractorRuntime): ExtractorRuntime

    @Binds
    @Singleton
    abstract fun bindLocalLlmEngine(impl: MediaPipeLocalLlmEngine): LocalLlmEngine
}
