package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

@Dao
interface SleepRecordDao {
    @Query("SELECT * FROM sleep_records WHERE ownerKey = :ownerKey ORDER BY dateKey DESC")
    fun observeAllSleepRecords(ownerKey: String): Flow<List<SleepRecordEntity>>

    @Query("SELECT * FROM sleep_records WHERE ownerKey = :ownerKey ORDER BY dateKey DESC")
    suspend fun getAllSleepRecordsOnce(ownerKey: String): List<SleepRecordEntity>

    @Query("SELECT * FROM sleep_records WHERE ownerKey = :ownerKey AND id = :id LIMIT 1")
    suspend fun getSleepRecordById(ownerKey: String, id: String): SleepRecordEntity?

    @Query("SELECT * FROM sleep_records WHERE ownerKey = :ownerKey AND dateKey = :dateKey LIMIT 1")
    suspend fun getSleepRecordByDateKey(ownerKey: String, dateKey: String): SleepRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSleepRecord(entity: SleepRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSleepRecords(entities: List<SleepRecordEntity>)

    @Query("DELETE FROM sleep_records WHERE ownerKey = :ownerKey AND id = :id")
    suspend fun deleteSleepRecordById(ownerKey: String, id: String)

    @Query("DELETE FROM sleep_records WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteSleepRecordsByIds(ownerKey: String, ids: List<String>)
}

/**
 * Lightweight in-memory fallback so existing unit tests constructing [WellnessRepository]
 * without a [SleepRecordDao] continue working unchanged while preserving ownerKey isolation.
 */
class InMemorySleepRecordDao : SleepRecordDao {
    private val state = MutableStateFlow<Map<Pair<String, String>, SleepRecordEntity>>(emptyMap())

    override fun observeAllSleepRecords(ownerKey: String): Flow<List<SleepRecordEntity>> =
        state.map { map ->
            map.values
                .filter { it.ownerKey == ownerKey }
                .sortedByDescending { it.dateKey }
        }

    override suspend fun getAllSleepRecordsOnce(ownerKey: String): List<SleepRecordEntity> =
        state.value.values
            .filter { it.ownerKey == ownerKey }
            .sortedByDescending { it.dateKey }

    override suspend fun getSleepRecordById(ownerKey: String, id: String): SleepRecordEntity? =
        state.value[ownerKey to id]

    override suspend fun getSleepRecordByDateKey(ownerKey: String, dateKey: String): SleepRecordEntity? =
        state.value.values.firstOrNull { it.ownerKey == ownerKey && it.dateKey == dateKey }

    override suspend fun upsertSleepRecord(entity: SleepRecordEntity) {
        state.update { it + ((entity.ownerKey to entity.id) to entity) }
    }

    override suspend fun upsertSleepRecords(entities: List<SleepRecordEntity>) {
        if (entities.isEmpty()) return
        state.update { current ->
            val next = current.toMutableMap()
            entities.forEach { next[it.ownerKey to it.id] = it }
            next
        }
    }

    override suspend fun deleteSleepRecordById(ownerKey: String, id: String) {
        state.update { it - (ownerKey to id) }
    }

    override suspend fun deleteSleepRecordsByIds(ownerKey: String, ids: List<String>) {
        if (ids.isEmpty()) return
        state.update { current ->
            val next = current.toMutableMap()
            ids.forEach { next.remove(ownerKey to it) }
            next
        }
    }
}
