package com.privacyvpn.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "audit_logs",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["severity"]),
        Index(value = ["domain"])
    ]
)
data class AuditLogEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "domain")
    val domain: String? = null,

    @ColumnInfo(name = "context")
    val context: String? = null,

    @ColumnInfo(name = "severity")
    val severity: String = "INFO",

    @ColumnInfo(name = "message")
    val message: String = "",

    @ColumnInfo(name = "fields_transformed")
    val fieldsTransformed: Int? = null,

    @ColumnInfo(name = "payload_size_bytes")
    val payloadSizeBytes: Int? = null
)
