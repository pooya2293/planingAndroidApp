package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM pending_sync_changes WHERE ownerKey = :ownerKey ORDER BY updatedAtMillis ASC")
    fun observePendingChanges(ownerKey: String): Flow<List<PendingSyncChangeEntity>>

    @Query("SELECT * FROM pending_sync_changes WHERE ownerKey = :ownerKey ORDER BY updatedAtMillis ASC")
    suspend fun getPendingChangesOnce(ownerKey: String): List<PendingSyncChangeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingChanges(items: List<PendingSyncChangeEntity>)

    @Query(
        "DELETE FROM pending_sync_changes " +
            "WHERE ownerKey = :ownerKey AND entityType = :entityType AND entityId IN (:entityIds)"
    )
    suspend fun deletePendingChangesForTypeAndIds(
        ownerKey: String,
        entityType: String,
        entityIds: List<String>
    )

    @Query(
        "UPDATE pending_sync_changes SET lastError = :error " +
            "WHERE ownerKey = :ownerKey AND entityType = :entityType AND entityId IN (:entityIds)"
    )
    suspend fun updatePendingErrorsForTypeAndIds(
        ownerKey: String,
        entityType: String,
        entityIds: List<String>,
        error: String?
    )

    @Query("DELETE FROM pending_sync_changes WHERE ownerKey = :ownerKey")
    suspend fun clearAllForOwner(ownerKey: String)
}

/**
 * Default in-memory SyncOutboxDao used by unit-test constructors that instantiate
 * WellnessRepository without passing a Room SyncOutboxDao.
 */
class InMemorySyncOutboxDao : SyncOutboxDao {
    private val itemsFlow = MutableStateFlow<List<PendingSyncChangeEntity>>(emptyList())

    override fun observePendingChanges(ownerKey: String): Flow<List<PendingSyncChangeEntity>> =
        itemsFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }.sortedBy { it.updatedAtMillis }
        }

    override suspend fun getPendingChangesOnce(ownerKey: String): List<PendingSyncChangeEntity> =
        itemsFlow.value.filter { it.ownerKey == ownerKey }.sortedBy { it.updatedAtMillis }

    override suspend fun upsertPendingChanges(items: List<PendingSyncChangeEntity>) {
        if (items.isEmpty()) return
        val map = itemsFlow.value.associateBy { Triple(it.ownerKey, it.entityType, it.entityId) }.toMutableMap()
        items.forEach { item ->
            map[Triple(item.ownerKey, item.entityType, item.entityId)] = item
        }
        itemsFlow.value = map.values.toList()
    }

    override suspend fun deletePendingChangesForTypeAndIds(
        ownerKey: String,
        entityType: String,
        entityIds: List<String>
    ) {
        if (entityIds.isEmpty()) return
        val idSet = entityIds.toSet()
        itemsFlow.value = itemsFlow.value.filterNot {
            it.ownerKey == ownerKey && it.entityType == entityType && it.entityId in idSet
        }
    }

    override suspend fun updatePendingErrorsForTypeAndIds(
        ownerKey: String,
        entityType: String,
        entityIds: List<String>,
        error: String?
    ) {
        if (entityIds.isEmpty()) return
        val idSet = entityIds.toSet()
        itemsFlow.value = itemsFlow.value.map { item ->
            if (item.ownerKey == ownerKey && item.entityType == entityType && item.entityId in idSet) {
                item.copy(lastError = error)
            } else {
                item
            }
        }
    }

    override suspend fun clearAllForOwner(ownerKey: String) {
        itemsFlow.value = itemsFlow.value.filterNot { it.ownerKey == ownerKey }
    }
}
