package com.localskills.app.engine.runtime

import com.localskills.app.BuildConfig
import com.localskills.app.skill.manifest.FieldType
import com.localskills.app.skill.manifest.SkillManifest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Extractor runtime that prefers the installed on-device LLM and falls back to
 * [EchoRuntime] while the model pack/runtime is absent.
 */
@Singleton
class LocalFirstExtractorRuntime @Inject constructor(
    private val localLlmEngine: LocalLlmEngine,
    private val fallback: EchoRuntime,
) : ExtractorRuntime {

    override val id: String
        get() = when {
            localLlmEngine.isReady -> localLlmEngine.id
            BuildConfig.DEBUG -> fallback.id
            else -> localLlmEngine.id
        }

    override val isReady: Boolean
        get() = localLlmEngine.isReady || (BuildConfig.DEBUG && fallback.isReady)

    override suspend fun extract(
        manifest: SkillManifest,
        input: ExtractorInput,
    ): ExtractorOutput {
        if (!localLlmEngine.isReady && BuildConfig.DEBUG) {
            return fallback.extract(manifest, input)
        } else if (!localLlmEngine.isReady) {
            return ExtractorOutput.Failure("On-device model is not installed")
        }

        return when (
            val generated = localLlmEngine.generate(
                prompt = buildPrompt(manifest, input),
                maxTokens = manifest.limits.maxModelTokens,
                timeoutMs = manifest.limits.maxRuntimeMs,
            )
        ) {
            is LocalLlmGeneration.Text -> {
                val json = extractJsonObject(generated.value)
                    ?: return ExtractorOutput.Failure("Model did not return a JSON object")
                ExtractorOutput.Json(json)
            }
            is LocalLlmGeneration.Failure -> ExtractorOutput.Failure(generated.reason, generated.cause)
        }
    }

    private fun buildPrompt(manifest: SkillManifest, input: ExtractorInput): String {
        val schema = manifest.outputSchema.entries.joinToString(separator = "\n") { (field, type) ->
            "- $field: ${type.promptName()}"
        }
        val evidence = listOfNotNull(
            input.text.takeIf { it.isNotBlank() }?.let { "TEXT:\n$it" },
            input.ocrText?.takeIf { it.isNotBlank() }?.let { "OCR:\n$it" },
        ).joinToString(separator = "\n\n")

        return """
            You are a private on-device extractor. Return one strict JSON object only.
            Do not include Markdown, comments, explanations, or fields not listed in the schema.

            Instruction:
            ${manifest.instruction}

            Schema:
            $schema

            Evidence:
            $evidence
        """.trimIndent()
    }

    private fun FieldType.promptName(): String = when (this) {
        FieldType.TEXT -> "string"
        FieldType.NUMBER -> "number"
        FieldType.DATE -> "date string in YYYY-MM-DD when possible"
        FieldType.BOOLEAN -> "boolean"
        FieldType.CURRENCY -> "currency string"
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val ch = text[index]
            when {
                escaped -> escaped = false
                ch == '\\' && inString -> escaped = true
                ch == '"' -> inString = !inString
                !inString && ch == '{' -> depth += 1
                !inString && ch == '}' -> {
                    depth -= 1
                    if (depth == 0) return text.substring(start, index + 1)
                }
            }
        }
        return null
    }
}
