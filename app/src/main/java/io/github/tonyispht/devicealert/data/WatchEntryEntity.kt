package io.github.tonyispht.devicealert.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.WatchEntry

@Entity(tableName = "watch_entries")
data class WatchEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    /** [MatchType] name. Stored as text so the schema stays readable and enum order can change. */
    val matchType: String,
    val matchValue: String,
    val nameContains: Boolean,
    val nameIgnoreCase: Boolean,
    val cooldownSeconds: Int,
    val soundUri: String?,
    val minRssi: Int?,
    val enabled: Boolean,
)

fun WatchEntryEntity.toDomain(): WatchEntry = WatchEntry(
    id = id,
    label = label,
    matchType = runCatching { MatchType.valueOf(matchType) }.getOrDefault(MatchType.NAME),
    matchValue = matchValue,
    nameContains = nameContains,
    nameIgnoreCase = nameIgnoreCase,
    cooldownSeconds = cooldownSeconds,
    soundUri = soundUri,
    minRssi = minRssi,
    enabled = enabled,
)

fun WatchEntry.toEntity(): WatchEntryEntity = WatchEntryEntity(
    id = id,
    label = label,
    matchType = matchType.name,
    matchValue = matchValue,
    nameContains = nameContains,
    nameIgnoreCase = nameIgnoreCase,
    cooldownSeconds = cooldownSeconds,
    soundUri = soundUri,
    minRssi = minRssi,
    enabled = enabled,
)
