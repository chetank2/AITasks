package com.localskills.app.data.db

import androidx.room.TypeConverter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

class Converters {
    @TypeConverter
    fun instantToEpochMillis(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun epochMillisToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun stringListToJson(value: List<String>?): String = Json.encodeToString(value.orEmpty())

    @TypeConverter
    fun jsonToStringList(value: String?): List<String> =
        value
            ?.takeIf { it.isNotBlank() }
            ?.let { Json.decodeFromString<List<String>>(it) }
            .orEmpty()
}
