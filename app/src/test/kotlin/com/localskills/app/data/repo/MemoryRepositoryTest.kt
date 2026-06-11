package com.localskills.app.data.repo

import com.localskills.app.data.db.dao.MemoryDao
import com.localskills.app.data.db.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MemoryRepositoryTest {

    private val dao = FakeMemoryDao()
    private val repository = MemoryRepository(dao)

    @Test
    fun `save creates a tagged memory row`() = runTest {
        val memory = repository.save(
            skillId = "skill-1",
            type = "fact",
            title = "Preference",
            body = "Prefers concise summaries",
            sourceResultId = "result-1",
            tags = listOf("preference", "summary"),
        )

        val stored = dao.findById(memory.id)

        assertNotNull(stored)
        assertEquals("skill-1", stored?.skillId)
        assertEquals("fact", stored?.type)
        assertEquals("Preference", stored?.title)
        assertEquals("Prefers concise summaries", stored?.body)
        assertEquals("result-1", stored?.sourceResultId)
        assertEquals(listOf("preference", "summary"), stored?.tags)
        assertEquals(stored?.createdAt, stored?.updatedAt)
    }

    @Test
    fun `upsert preserves original creation time and refreshes update time`() = runTest {
        val createdAt = Instant.parse("2026-05-06T00:00:00Z")
        val original = MemoryEntity(
            id = "memory-1",
            skillId = null,
            type = "note",
            title = null,
            body = "Original",
            sourceResultId = null,
            createdAt = createdAt,
            updatedAt = createdAt,
        )
        dao.upsert(original)

        val updated = repository.upsert(original.copy(body = "Updated"))

        assertEquals(createdAt, updated.createdAt)
        assertEquals("Updated", dao.findById("memory-1")?.body)
        assertTrue(updated.updatedAt >= createdAt)
    }
}

private class FakeMemoryDao : MemoryDao {
    private val rows = MutableStateFlow<Map<String, MemoryEntity>>(emptyMap())

    override fun observeAll(): Flow<List<MemoryEntity>> =
        rows.map { it.values.sortedByDescending(MemoryEntity::updatedAt) }

    override fun observeForSkill(skillId: String, includeGlobal: Boolean): Flow<List<MemoryEntity>> =
        rows.map { values ->
            values.values
                .filter { it.skillId == skillId || (includeGlobal && it.skillId == null) }
                .sortedByDescending(MemoryEntity::updatedAt)
        }

    override suspend fun listRecent(limit: Int, offset: Int): List<MemoryEntity> =
        rows.value.values
            .sortedByDescending(MemoryEntity::updatedAt)
            .drop(offset)
            .take(limit)

    override suspend fun listForSkill(
        skillId: String,
        includeGlobal: Boolean,
        limit: Int,
        offset: Int,
    ): List<MemoryEntity> =
        rows.value.values
            .filter { it.skillId == skillId || (includeGlobal && it.skillId == null) }
            .sortedByDescending(MemoryEntity::updatedAt)
            .drop(offset)
            .take(limit)

    override suspend fun search(
        query: String,
        skillId: String?,
        includeGlobal: Boolean,
        type: String?,
        limit: Int,
    ): List<MemoryEntity> =
        rows.value.values
            .filter { skillId == null || it.skillId == skillId || (includeGlobal && it.skillId == null) }
            .filter { type == null || it.type == type }
            .filter {
                it.title?.contains(query, ignoreCase = true) == true ||
                    it.body.contains(query, ignoreCase = true) ||
                    it.tags.any { tag -> tag.contains(query, ignoreCase = true) }
            }
            .sortedByDescending(MemoryEntity::updatedAt)
            .take(limit)

    override suspend fun findById(id: String): MemoryEntity? = rows.value[id]

    override suspend fun upsert(memory: MemoryEntity) {
        rows.value = rows.value + (memory.id to memory)
    }

    override suspend fun deleteById(id: String) {
        rows.value = rows.value - id
    }

    override suspend fun clearForSkill(skillId: String) {
        rows.value = rows.value.filterValues { it.skillId != skillId }
    }

    override suspend fun clear() {
        rows.value = emptyMap()
    }
}
