package com.localskills.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.localskills.app.data.db.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query(
        """
        SELECT * FROM memories
        WHERE skillId = :skillId OR (:includeGlobal = 1 AND skillId IS NULL)
        ORDER BY updatedAt DESC
        """
    )
    fun observeForSkill(skillId: String, includeGlobal: Boolean = true): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun listRecent(limit: Int = 50, offset: Int = 0): List<MemoryEntity>

    @Query(
        """
        SELECT * FROM memories
        WHERE skillId = :skillId OR (:includeGlobal = 1 AND skillId IS NULL)
        ORDER BY updatedAt DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun listForSkill(
        skillId: String,
        includeGlobal: Boolean = true,
        limit: Int = 50,
        offset: Int = 0,
    ): List<MemoryEntity>

    @Query(
        """
        SELECT * FROM memories
        WHERE (:skillId IS NULL OR skillId = :skillId OR (:includeGlobal = 1 AND skillId IS NULL))
            AND (:type IS NULL OR type = :type)
            AND (
                title LIKE '%' || :query || '%'
                OR body LIKE '%' || :query || '%'
                OR tags LIKE '%' || :query || '%'
            )
        ORDER BY updatedAt DESC
        LIMIT :limit
        """
    )
    suspend fun search(
        query: String,
        skillId: String? = null,
        includeGlobal: Boolean = true,
        type: String? = null,
        limit: Int = 50,
    ): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun findById(id: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM memories WHERE skillId = :skillId")
    suspend fun clearForSkill(skillId: String)

    @Query("DELETE FROM memories")
    suspend fun clear()
}
