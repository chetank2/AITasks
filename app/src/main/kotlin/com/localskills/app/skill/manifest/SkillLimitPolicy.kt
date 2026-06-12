package com.localskills.app.skill.manifest

/**
 * Central resource caps enforced for authored, imported, and persisted skills.
 */
object SkillLimitPolicy {
    const val MAX_INPUT_CHARS_CAP: Int = 64_000
    const val MAX_OCR_PAGES_CAP: Int = 10
    const val MAX_MODEL_TOKENS_CAP: Int = 16_384
    const val MAX_RUNTIME_MS_CAP: Long = 30_000
    const val MIN_RUNTIME_MS: Long = 250

    fun clamp(limits: Limits): Limits = Limits(
        maxInputChars = limits.maxInputChars.coerceIn(1, MAX_INPUT_CHARS_CAP),
        maxOcrPages = limits.maxOcrPages.coerceIn(0, MAX_OCR_PAGES_CAP),
        maxModelTokens = limits.maxModelTokens.coerceIn(1, MAX_MODEL_TOKENS_CAP),
        maxRuntimeMs = limits.maxRuntimeMs.coerceIn(MIN_RUNTIME_MS, MAX_RUNTIME_MS_CAP),
    )
}
