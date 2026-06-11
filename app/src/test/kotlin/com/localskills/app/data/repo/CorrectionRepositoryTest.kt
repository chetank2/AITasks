package com.localskills.app.data.repo

import com.localskills.app.data.db.dao.CorrectionDao
import com.localskills.app.data.db.entity.CorrectionEntity
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant

class CorrectionRepositoryTest {

    private val dao = FakeCorrectionDao()
    private val repository = CorrectionRepository(dao)

    @Test
    fun `context hash is normalized and privacy preserving`() {
        val hash = repository.contextHash(inputText = "  Coffee\nShop   Total  ", ocrText = "RS 100")
        val sameHash = repository.contextHash(inputText = "coffee shop total", ocrText = "rs   100")

        assertEquals(sameHash, hash)
        assertNotEquals("coffee shop total rs 100", hash)
        assertEquals(64, hash.length)
    }

    @Test
    fun `records one correction for each edited field`() = runTest {
        val corrections = repository.recordCorrectionsFromEdit(
            skillId = "expense.v1",
            contextHash = "ctx",
            originalPayloadJson = """{"merchant":"Starbaks","amount":100.0,"autopay":false}""",
            editedPayloadJson = """{"merchant":"Starbucks","amount":100.0,"autopay":true}""",
            createdAt = Instant.parse("2026-05-06T10:00:00Z"),
        )

        assertEquals(2, corrections.size)
        assertEquals(listOf("merchant", "autopay"), corrections.map { it.fieldName })
        assertEquals("Starbaks", corrections.first().originalValue)
        assertEquals("Starbucks", corrections.first().correctedValue)
        assertEquals(corrections, dao.rows)
    }

    @Test
    fun `applies matching corrections and keeps primitive value types`() = runTest {
        repository.recordCorrectionsFromEdit(
            skillId = "expense.v1",
            contextHash = "ctx",
            originalPayloadJson = """{"merchant":"Starbaks","amount":100.0,"autopay":false}""",
            editedPayloadJson = """{"merchant":"Starbucks","amount":101.5,"autopay":true}""",
            createdAt = Instant.parse("2026-05-06T10:00:00Z"),
        )

        val updatedJson = repository.applyCorrections(
            payloadJson = """{"merchant":"Starbaks","amount":100.0,"autopay":false}""",
            corrections = dao.findMatches("expense.v1", "ctx"),
        )
        val updated = Json.parseToJsonElement(updatedJson) as JsonObject

        assertEquals("Starbucks", updated["merchant"]!!.jsonPrimitive.content)
        assertEquals(101.5, updated["amount"]!!.jsonPrimitive.double, 0.0001)
        assertEquals(true, updated["autopay"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `does not apply stale correction when original value no longer matches`() = runTest {
        val corrections = repository.recordCorrectionsFromEdit(
            skillId = "expense.v1",
            contextHash = "ctx",
            originalPayloadJson = """{"merchant":"Starbaks"}""",
            editedPayloadJson = """{"merchant":"Starbucks"}""",
            createdAt = Instant.parse("2026-05-06T10:00:00Z"),
        )

        val updatedJson = repository.applyCorrections(
            payloadJson = """{"merchant":"Blue Bottle"}""",
            corrections = corrections,
        )
        val updated = Json.parseToJsonElement(updatedJson) as JsonObject

        assertEquals("Blue Bottle", updated["merchant"]!!.jsonPrimitive.content)
    }

    @Test
    fun `added field correction only fills a missing field`() = runTest {
        val corrections = repository.recordCorrectionsFromEdit(
            skillId = "expense.v1",
            contextHash = "ctx",
            originalPayloadJson = """{"merchant":"Shop"}""",
            editedPayloadJson = """{"merchant":"Shop","category":"Meals"}""",
            createdAt = Instant.parse("2026-05-06T10:00:00Z"),
        )

        val filledJson = repository.applyCorrections(
            payloadJson = """{"merchant":"Shop"}""",
            corrections = corrections,
        )
        val unchangedJson = repository.applyCorrections(
            payloadJson = """{"merchant":"Shop","category":"Travel"}""",
            corrections = corrections,
        )

        val filled = Json.parseToJsonElement(filledJson) as JsonObject
        val unchanged = Json.parseToJsonElement(unchangedJson) as JsonObject
        assertEquals("Meals", filled["category"]!!.jsonPrimitive.content)
        assertEquals("Travel", unchanged["category"]!!.jsonPrimitive.content)
    }

    private class FakeCorrectionDao : CorrectionDao {
        val rows = mutableListOf<CorrectionEntity>()

        override suspend fun findMatches(skillId: String, contextHash: String): List<CorrectionEntity> =
            rows
                .filter { it.skillId == skillId && it.contextHash == contextHash }
                .sortedByDescending { it.createdAt }

        override suspend fun upsert(correction: CorrectionEntity) {
            rows.removeAll { it.id == correction.id }
            rows += correction
        }
    }
}
