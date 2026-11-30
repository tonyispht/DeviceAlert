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
)
