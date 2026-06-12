package com.localskills.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.localskills.app.data.db.dao.CorrectionDao
import com.localskills.app.data.db.dao.MemoryDao
import com.localskills.app.data.db.dao.ResultDao
import com.localskills.app.data.db.dao.RuleDao
import com.localskills.app.data.db.dao.RunDao
import com.localskills.app.data.db.dao.SkillDao
import com.localskills.app.data.db.entity.CorrectionEntity
import com.localskills.app.data.db.entity.MemoryEntity
import com.localskills.app.data.db.entity.ResultEntity
import com.localskills.app.data.db.entity.RuleEntity
import com.localskills.app.data.db.entity.RunEntity
import com.localskills.app.data.db.entity.SkillEntity

@Database(
    entities = [
        SkillEntity::class,
        RunEntity::class,
        ResultEntity::class,
        RuleEntity::class,
        CorrectionEntity::class,
        MemoryEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun skillDao(): SkillDao
    abstract fun runDao(): RunDao
    abstract fun resultDao(): ResultDao
    abstract fun ruleDao(): RuleDao
    abstract fun correctionDao(): CorrectionDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        const val NAME: String = "local-skills.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `memories` (
                        `id` TEXT NOT NULL,
                        `skillId` TEXT,
                        `type` TEXT NOT NULL,
                        `title` TEXT,
                        `body` TEXT NOT NULL,
                        `sourceResultId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `tags` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`skillId`) REFERENCES `skills`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`sourceResultId`) REFERENCES `results`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_skillId` ON `memories` (`skillId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_type` ON `memories` (`type`)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_memories_sourceResultId` ON `memories` (`sourceResultId`)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_createdAt` ON `memories` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_updatedAt` ON `memories` (`updatedAt`)")
            }
        }
    }
}
