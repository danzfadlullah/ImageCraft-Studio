package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMillis DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE projectId = :projectId LIMIT 1")
    suspend fun getProjectById(projectId: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE projectId = :projectId")
    suspend fun deleteProjectById(projectId: String)
}

@Dao
interface InstalledModelDao {
    @Query("SELECT * FROM installed_models ORDER BY isActive DESC, addedAtMillis DESC")
    fun observeAllModels(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE isActive = 1 LIMIT 1")
    fun observeActiveModel(): Flow<InstalledModelEntity?>

    @Query("SELECT * FROM installed_models WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveModel(): InstalledModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: InstalledModelEntity)

    @Query("UPDATE installed_models SET isActive = CASE WHEN id = :modelId THEN 1 ELSE 0 END")
    suspend fun setActiveModel(modelId: String)

    @Query("UPDATE installed_models SET isActive = 0")
    suspend fun clearActiveModel()

    @Query("DELETE FROM installed_models WHERE id = :modelId")
    suspend fun deleteModelById(modelId: String)
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM user_presets ORDER BY createdAtMillis DESC")
    fun observePresets(): Flow<List<PresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(preset: PresetEntity)

    @Query("DELETE FROM user_presets WHERE presetId = :presetId")
    suspend fun deletePreset(presetId: String)
}
