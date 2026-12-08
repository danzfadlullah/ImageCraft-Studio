package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val projectId: String,
    val title: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val layerCount: Int,
    val thumbnailPath: String?,
    val documentJson: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val source: String,
    val format: String,
    val repoOrOrigin: String,
    val localPathOrEndpoint: String,
    val sizeBytes: Long,
    val minRamGb: Double,
    val isActive: Boolean,
    val addedAtMillis: Long
)

@Entity(tableName = "user_presets")
data class PresetEntity(
    @PrimaryKey val presetId: String,
    val name: String,
    val toneJson: String,
    val curvesJson: String,
    val createdAtMillis: Long
)
