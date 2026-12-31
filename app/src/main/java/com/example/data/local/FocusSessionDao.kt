package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusSessionDao {
    @Query("SELECT * FROM focus_sessions WHERE ownerKey = :ownerKey AND blockId = :blockId LIMIT 1")
    fun observeSessionForBlock(ownerKey: String, blockId: String): Flow<FocusSessionEntity?>

    @Query("SELECT * FROM focus_sessions WHERE ownerKey = :ownerKey AND blockId = :blockId LIMIT 1")
    suspend fun getSessionForBlockOnce(ownerKey: String, blockId: String): FocusSessionEntity?

    @Query("SELECT * FROM focus_sessions WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    fun observeSessionsForDate(ownerKey: String, dateKey: String): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions WHERE ownerKey = :ownerKey AND dateKey = :dateKey")
    suspend fun getSessionsForDateOnce(ownerKey: String, dateKey: String): List<FocusSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_intervals WHERE ownerKey = :ownerKey AND sessionId = :sessionId ORDER BY sequenceOrder ASC, startWallMs ASC")
    fun observeIntervalsForSession(ownerKey: String, sessionId: String): Flow<List<FocusIntervalEntity>>

    @Query("SELECT * FROM focus_intervals WHERE ownerKey = :ownerKey AND sessionId = :sessionId ORDER BY sequenceOrder ASC, startWallMs ASC")
    suspend fun getIntervalsForSessionOnce(ownerKey: String, sessionId: String): List<FocusIntervalEntity>

    @Query("SELECT * FROM focus_intervals WHERE ownerKey = :ownerKey AND sessionId IN (:sessionIds) ORDER BY sequenceOrder ASC, startWallMs ASC")
    fun observeIntervalsForSessions(ownerKey: String, sessionIds: List<String>): Flow<List<FocusIntervalEntity>>

    @Query("SELECT * FROM focus_intervals WHERE ownerKey = :ownerKey AND blockId = :blockId ORDER BY sequenceOrder ASC, startWallMs ASC")
    fun observeIntervalsForBlock(ownerKey: String, blockId: String): Flow<List<FocusIntervalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInterval(interval: FocusIntervalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIntervals(intervals: List<FocusIntervalEntity>)

    @Query("DELETE FROM focus_intervals WHERE ownerKey = :ownerKey AND blockId = :blockId")
    suspend fun deleteIntervalsForBlock(ownerKey: String, blockId: String)

    @Query("DELETE FROM focus_sessions WHERE ownerKey = :ownerKey AND blockId = :blockId")
    suspend fun deleteSessionForBlock(ownerKey: String, blockId: String)

    @Query("DELETE FROM focus_intervals WHERE ownerKey = :ownerKey AND blockId IN (:blockIds)")
    suspend fun deleteIntervalsForBlocks(ownerKey: String, blockIds: List<String>)

    @Query("DELETE FROM focus_sessions WHERE ownerKey = :ownerKey AND blockId IN (:blockIds)")
    suspend fun deleteSessionsForBlocks(ownerKey: String, blockIds: List<String>)
}

class InMemoryFocusSessionDao : FocusSessionDao {
    private val sessionsFlow = kotlinx.coroutines.flow.MutableStateFlow<Map<Pair<String, String>, FocusSessionEntity>>(emptyMap())
    private val intervalsFlow = kotlinx.coroutines.flow.MutableStateFlow<Map<Pair<String, String>, FocusIntervalEntity>>(emptyMap())

    override fun observeSessionForBlock(ownerKey: String, blockId: String): Flow<FocusSessionEntity?> =
        kotlinx.coroutines.flow.flow {
            sessionsFlow.collect { map ->
                emit(map.values.firstOrNull { it.ownerKey == ownerKey && it.blockId == blockId })
            }
        }

    override suspend fun getSessionForBlockOnce(ownerKey: String, blockId: String): FocusSessionEntity? =
        sessionsFlow.value.values.firstOrNull { it.ownerKey == ownerKey && it.blockId == blockId }

    override fun observeSessionsForDate(ownerKey: String, dateKey: String): Flow<List<FocusSessionEntity>> =
        kotlinx.coroutines.flow.flow {
            sessionsFlow.collect { map ->
                emit(map.values.filter { it.ownerKey == ownerKey && it.dateKey == dateKey })
            }
        }

    override suspend fun getSessionsForDateOnce(ownerKey: String, dateKey: String): List<FocusSessionEntity> =
        sessionsFlow.value.values.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }

    override suspend fun upsertSession(session: FocusSessionEntity) {
        sessionsFlow.value = sessionsFlow.value.toMutableMap().apply {
            // Keep uniqueness on (ownerKey, blockId)
            entries.removeAll { it.value.ownerKey == session.ownerKey && it.value.blockId == session.blockId && it.key.second != session.sessionId }
            put(session.ownerKey to session.sessionId, session)
        }
    }

    override fun observeIntervalsForSession(ownerKey: String, sessionId: String): Flow<List<FocusIntervalEntity>> =
        kotlinx.coroutines.flow.flow {
            intervalsFlow.collect { map ->
                emit(
                    map.values
                        .filter { it.ownerKey == ownerKey && it.sessionId == sessionId }
                        .sortedWith(compareBy<FocusIntervalEntity> { it.sequenceOrder }.thenBy { it.startWallMs })
                )
            }
        }

    override suspend fun getIntervalsForSessionOnce(ownerKey: String, sessionId: String): List<FocusIntervalEntity> =
        intervalsFlow.value.values
            .filter { it.ownerKey == ownerKey && it.sessionId == sessionId }
            .sortedWith(compareBy<FocusIntervalEntity> { it.sequenceOrder }.thenBy { it.startWallMs })

    override fun observeIntervalsForSessions(ownerKey: String, sessionIds: List<String>): Flow<List<FocusIntervalEntity>> =
        kotlinx.coroutines.flow.flow {
            val idSet = sessionIds.toSet()
            intervalsFlow.collect { map ->
                emit(
                    map.values
                        .filter { it.ownerKey == ownerKey && it.sessionId in idSet }
                        .sortedWith(compareBy<FocusIntervalEntity> { it.sequenceOrder }.thenBy { it.startWallMs })
                )
            }
        }

    override fun observeIntervalsForBlock(ownerKey: String, blockId: String): Flow<List<FocusIntervalEntity>> =
        kotlinx.coroutines.flow.flow {
            intervalsFlow.collect { map ->
                emit(
                    map.values
                        .filter { it.ownerKey == ownerKey && it.blockId == blockId }
                        .sortedWith(compareBy<FocusIntervalEntity> { it.sequenceOrder }.thenBy { it.startWallMs })
                )
            }
        }

    override suspend fun upsertInterval(interval: FocusIntervalEntity) {
        intervalsFlow.value = intervalsFlow.value.toMutableMap().apply {
            put(interval.ownerKey to interval.id, interval)
        }
    }

    override suspend fun upsertIntervals(intervals: List<FocusIntervalEntity>) {
        if (intervals.isEmpty()) return
        intervalsFlow.value = intervalsFlow.value.toMutableMap().apply {
            intervals.forEach { put(it.ownerKey to it.id, it) }
        }
    }

    override suspend fun deleteIntervalsForBlock(ownerKey: String, blockId: String) {
        intervalsFlow.value = intervalsFlow.value.filterValues { !(it.ownerKey == ownerKey && it.blockId == blockId) }
    }

    override suspend fun deleteSessionForBlock(ownerKey: String, blockId: String) {
        sessionsFlow.value = sessionsFlow.value.filterValues { !(it.ownerKey == ownerKey && it.blockId == blockId) }
    }

    override suspend fun deleteIntervalsForBlocks(ownerKey: String, blockIds: List<String>) {
        val idSet = blockIds.toSet()
        intervalsFlow.value = intervalsFlow.value.filterValues { !(it.ownerKey == ownerKey && it.blockId in idSet) }
    }

    override suspend fun deleteSessionsForBlocks(ownerKey: String, blockIds: List<String>) {
        val idSet = blockIds.toSet()
        sessionsFlow.value = sessionsFlow.value.filterValues { !(it.ownerKey == ownerKey && it.blockId in idSet) }
    }
}
