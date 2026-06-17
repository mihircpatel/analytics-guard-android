package com.privacyvpn.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "rule_sets",
    indices = [
        Index(value = ["domain"]),
        Index(value = ["is_active"])
    ]
)
data class RuleSet(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "domain")
    val domain: String,

    @ColumnInfo(name = "field_name")
    val fieldName: String,

    @ColumnInfo(name = "action")
    val action: String = "MASK",

    @ColumnInfo(name = "mask_char")
    val maskChar: String = "*",

    @ColumnInfo(name = "mask_length")
    val maskLength: Int = 8,

    @ColumnInfo(name = "pattern")
    val pattern: String? = null,

    @ColumnInfo(name = "priority")
    val priority: Int = 0,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)
