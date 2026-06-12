package com.localskills.app.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

/**
 * Local memory saved by skills for later recall. A null [skillId] represents
 * global memory that is not owned by a specific installed skill.
 */
@Entity(
    tableName = "memories",
    foreignKeys = [
        ForeignKey(
            entity = SkillEntity::class,
            parentColumns = ["id"],
            childColumns = ["skillId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ResultEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceResultId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("skillId"),
        Index("type"),
        Index("sourceResultId"),
        Index("createdAt"),
        Index("updatedAt"),
    ],
)
data class MemoryEntity(
    @PrimaryKey val id: String,
    val skillId: String?,
    val type: String,
    val title: String?,
    val body: String,
    val sourceResultId: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val tags: List<String> = emptyList(),
)
