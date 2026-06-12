package com.localskills.app.data.repo

import com.localskills.app.data.db.dao.MemoryDao
import com.localskills.app.data.db.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao,
) {

    fun observeAll(): Flow<List<MemoryEntity>> = memoryDao.observeAll()

    fun observeForSkill(
        skillId: String,
        includeGlobal: Boolean = true,
    ): Flow<List<MemoryEntity>> = memoryDao.observeForSkill(skillId, includeGlobal)

    suspend fun listRecent(limit: Int = 50, offset: Int = 0): List<MemoryEntity> =
        memoryDao.listRecent(limit, offset)

    suspend fun listForSkill(
        skillId: String,
        includeGlobal: Boolean = true,
        limit: Int = 50,
        offset: Int = 0,
    ): List<MemoryEntity> = memoryDao.listForSkill(skillId, includeGlobal, limit, offset)

    suspend fun search(
        query: String,
        skillId: String? = null,
        includeGlobal: Boolean = true,
        type: String? = null,
        limit: Int = 50,
    ): List<MemoryEntity> = memoryDao.search(query, skillId, includeGlobal, type, limit)

    suspend fun findById(id: String): MemoryEntity? = memoryDao.findById(id)

    suspend fun save(
        skillId: String?,
        type: String,
        body: String,
        title: String? = null,
        sourceResultId: String? = null,
        tags: List<String> = emptyList(),
    ): MemoryEntity {
        val now = Instant.now()
        val memory = MemoryEntity(
            id = UUID.randomUUID().toString(),
            skillId = skillId,
            type = type,
            title = title,
            body = body,
            sourceResultId = sourceResultId,
            createdAt = now,
            updatedAt = now,
            tags = tags,
        )
        memoryDao.upsert(memory)
        return memory
    }

    suspend fun upsert(memory: MemoryEntity): MemoryEntity {
        val existing = memoryDao.findById(memory.id)
        val now = Instant.now()
        val updated = memory.copy(
            createdAt = existing?.createdAt ?: memory.createdAt,
            updatedAt = now,
        )
        memoryDao.upsert(updated)
        return updated
    }

    suspend fun delete(id: String) {
        memoryDao.deleteById(id)
    }

    suspend fun clearForSkill(skillId: String) {
        memoryDao.clearForSkill(skillId)
    }

    suspend fun clear() {
        memoryDao.clear()
    }
}
