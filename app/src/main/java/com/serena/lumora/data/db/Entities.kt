package com.serena.lumora.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "captures")
data class CaptureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val fileName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val iso: Int = 0,
    val exposureMs: Long = 0,
    val focalMm: Float = 0f,
    val zoomRatio: Float = 1f,
    val cameraId: String = "",
    val lensLabel: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val presetId: Long = -1,
    val presetName: String = "",
    /** Serialized FilmSettings recipe used at capture time (complete Lumora recipe). */
    val recipeJson: String = "",
    val favorite: Boolean = false,
    val editedUri: String? = null
)

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val author: String = "Lumora user",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Serialized LumoraConfig (schema-lumora.config). */
    val json: String,
    val builtIn: Boolean = false,
    val favorite: Boolean = false,
    val source: String = "lumora", // lumora | lmc-import
    val deviceModel: String = "",
    val previewUri: String? = null
)
