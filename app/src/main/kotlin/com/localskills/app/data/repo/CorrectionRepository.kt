package com.localskills.app.data.repo

import com.localskills.app.data.db.dao.CorrectionDao
import com.localskills.app.data.db.entity.CorrectionEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores and reapplies user review edits without retaining the raw input.
 * Corrections are scoped by skill and a normalized context hash, then applied
 * only to top-level fields in extractor JSON.
 */
@Singleton
class CorrectionRepository @Inject constructor(
    private val correctionDao: CorrectionDao,
) {

    fun contextHash(inputText: String?, ocrText: String? = null): String {
        val normalized = listOf(inputText, ocrText)
            .filterNotNull()
            .joinToString(separator = "\n")
            .normalizeForHash()
        return sha256(normalized)
    }

    suspend fun recordCorrectionsFromEdit(
        skillId: String,
        originalPayloadJson: String,
        editedPayloadJson: String,
        inputText: String?,
        ocrText: String? = null,
        createdAt: Instant = Instant.now(),
    ): List<CorrectionEntity> {
        val contextHash = contextHash(inputText = inputText, ocrText = ocrText)
        return recordCorrectionsFromEdit(
            skillId = skillId,
            contextHash = contextHash,
            originalPayloadJson = originalPayloadJson,
            editedPayloadJson = editedPayloadJson,
            createdAt = createdAt,
        )
    }

    suspend fun recordCorrectionsFromEdit(
        skillId: String,
        contextHash: String,
        originalPayloadJson: String,
        editedPayloadJson: String,
        createdAt: Instant = Instant.now(),
    ): List<CorrectionEntity> {
        val original = parseObjectOrNull(originalPayloadJson) ?: return emptyList()
        val edited = parseObjectOrNull(editedPayloadJson) ?: return emptyList()
        val corrections = edited.entries
            .filter { (field, editedValue) -> original[field] != editedValue }
            .map { (field, editedValue) ->
                val originalValue = original[field]?.toStoredValue()
                val correctedValue = editedValue.toStoredValue() ?: ""
                CorrectionEntity(
                    id = correctionId(
                        skillId = skillId,
                        contextHash = contextHash,
                        fieldName = field,
                        correctedValue = correctedValue,
                    ),
                    skillId = skillId,
                    fieldName = field,
                    originalValue = originalValue,
                    correctedValue = correctedValue,
                    contextHash = contextHash,
                    createdAt = createdAt,
                )
            }

        corrections.forEach { correctionDao.upsert(it) }
        return corrections
    }

    suspend fun findCorrections(
        skillId: String,
        inputText: String?,
        ocrText: String? = null,
    ): List<CorrectionEntity> =
        findCorrections(skillId = skillId, contextHash = contextHash(inputText, ocrText))

    suspend fun findCorrections(skillId: String, contextHash: String): List<CorrectionEntity> =
        correctionDao.findMatches(skillId = skillId, contextHash = contextHash)

    suspend fun applyCorrections(
        skillId: String,
        payloadJson: String,
        inputText: String?,
        ocrText: String? = null,
    ): String = applyCorrections(
        payloadJson = payloadJson,
        corrections = findCorrections(skillId = skillId, inputText = inputText, ocrText = ocrText),
    )

    fun applyCorrections(
        payloadJson: String,
        corrections: List<CorrectionEntity>,
    ): String {
        val payload = parseObjectOrNull(payloadJson) ?: return payloadJson
        if (corrections.isEmpty()) return payloadJson

        val correctionByField = linkedMapOf<String, CorrectionEntity>()
        corrections.forEach { correction ->
            correctionByField.putIfAbsent(correction.fieldName, correction)
        }
        val updated = payload.toMutableMap()
        correctionByField.forEach { (field, correction) ->
            val currentValue = updated[field]
            val matchesOriginal = if (correction.originalValue == null) {
                currentValue == null || currentValue is JsonNull
            } else {
                currentValue?.toStoredValue() == correction.originalValue
            }
            if (matchesOriginal) {
                updated[field] = correction.correctedValue.toJsonValueLike(currentValue)
            }
        }
        return Json.encodeToString(JsonObject(updated))
    }

    private fun correctionId(
        skillId: String,
        contextHash: String,
        fieldName: String,
        correctedValue: String,
    ): String = sha256(listOf(skillId, contextHash, fieldName, correctedValue).joinToString("|"))

    private fun parseObjectOrNull(payloadJson: String): JsonObject? =
        runCatching { Json.parseToJsonElement(payloadJson) as? JsonObject }.getOrNull()

    private fun String.normalizeForHash(): String =
        lowercase()
            .trim()
            .replace(Regex("\\s+"), " ")

    private fun JsonElement.toStoredValue(): String? = when (this) {
        JsonNull -> null
        is JsonPrimitive -> content
        else -> Json.encodeToString(this)
    }

    private fun String.toJsonValueLike(existing: JsonElement?): JsonElement {
        val primitive = existing as? JsonPrimitive
        return when {
            primitive != null && !primitive.isString && primitive.booleanOrNull != null ->
                JsonPrimitive(toBooleanStrictOrNull() ?: return JsonPrimitive(this))
            primitive != null && !primitive.isString && primitive.doubleOrNull != null ->
                toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(this)
            else -> JsonPrimitive(this)
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }
}
