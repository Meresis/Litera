package com.litera.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SagaDao {

    @Query("SELECT * FROM sagas ORDER BY name COLLATE NOCASE ASC")
    fun observeAllSagas(): Flow<List<SagaEntity>>

    @Query("SELECT * FROM sagas ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllSagasOnce(): List<SagaEntity>

    @Query("SELECT * FROM sagas WHERE id = :id LIMIT 1")
    fun observeSagaById(id: Long): Flow<SagaEntity?>

    @Query("SELECT * FROM sagas WHERE id = :id LIMIT 1")
    suspend fun getSagaById(id: Long): SagaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(saga: SagaEntity): Long

    @Update
    suspend fun update(saga: SagaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(sagas: List<SagaEntity>)

    @Query("DELETE FROM sagas WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM sagas")
    suspend fun deleteAll()
}
