package io.github.tonyispht.devicealert.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One row of detection history. */
@Entity(tableName = "detections")
data class DetectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMillis: Long,
    val entryId: Long,
    val label: String,
    val address: String,
    val advertisedName: String?,
    val rssi: Int,
    /** Name of an AlertKind; null on rows from older versions. */
    val kind: String? = null,
    /** Reasons, one per line. */
    val why: String? = null,
    /** Devices behind the alert, one per line. */
    val keys: String? = null,
) {
    fun whyList(): List<String> = why?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** Older rows have only the address. */
    fun keyList(): List<String> = keys?.split('\n')?.filter { it.isNotBlank() } ?: listOf(address)
}
