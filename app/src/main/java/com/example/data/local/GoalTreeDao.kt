package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

@Dao
interface GoalTreeDao {

    @Query("SELECT * FROM goal_nodes WHERE ownerKey = :ownerKey ORDER BY level ASC, sortOrder ASC")
    fun observeAllGoalNodes(ownerKey: String): Flow<List<GoalNodeEntity>>

    @Query("SELECT * FROM goal_nodes WHERE ownerKey = :ownerKey ORDER BY level ASC, sortOrder ASC")
    suspend fun getAllGoalNodesOnce(ownerKey: String): List<GoalNodeEntity>

    @Query("SELECT * FROM goal_nodes WHERE id = :id AND ownerKey = :ownerKey")
    suspend fun getGoalNodeById(id: String, ownerKey: String): GoalNodeEntity?

    @Query("SELECT COUNT(*) FROM goal_nodes WHERE ownerKey = :ownerKey AND parentGoalId IS NULL")
    suspend fun countRootGoalNodes(ownerKey: String): Int

    @Query("SELECT COUNT(*) FROM goal_nodes WHERE ownerKey = :ownerKey AND parentGoalId = :parentId")
    suspend fun countChildGoalNodes(parentId: String, ownerKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalNode(entity: GoalNodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalNodes(entities: List<GoalNodeEntity>)

    @Query("DELETE FROM goal_nodes WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteGoalNodesByIds(ids: List<String>, ownerKey: String)

    @Query("SELECT * FROM goal_activities WHERE ownerKey = :ownerKey AND isArchived = 0 ORDER BY sortOrder ASC")
    fun observeActiveGoalActivities(ownerKey: String): Flow<List<GoalActivityEntity>>

    @Query("SELECT * FROM goal_activities WHERE ownerKey = :ownerKey ORDER BY sortOrder ASC")
    fun observeAllGoalActivities(ownerKey: String): Flow<List<GoalActivityEntity>>

    @Query("SELECT * FROM goal_activities WHERE ownerKey = :ownerKey ORDER BY sortOrder ASC")
    suspend fun getAllGoalActivitiesOnce(ownerKey: String): List<GoalActivityEntity>

    @Query("SELECT * FROM goal_activities WHERE id = :id AND ownerKey = :ownerKey")
    suspend fun getGoalActivityById(id: String, ownerKey: String): GoalActivityEntity?

    @Query("SELECT * FROM goal_activities WHERE goalId = :goalId AND ownerKey = :ownerKey AND isArchived = 0 ORDER BY sortOrder ASC")
    suspend fun getActiveGoalActivitiesForGoalOnce(goalId: String, ownerKey: String): List<GoalActivityEntity>

    @Query("SELECT COUNT(*) FROM goal_activities WHERE ownerKey = :ownerKey")
    suspend fun countAllGoalActivities(ownerKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalActivity(entity: GoalActivityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoalActivities(entities: List<GoalActivityEntity>)

    @Query("DELETE FROM goal_activities WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteGoalActivitiesByIds(ids: List<String>, ownerKey: String)

    @Query("UPDATE goal_activities SET isArchived = 1 WHERE ownerKey = :ownerKey AND goalId IN (:goalIds)")
    suspend fun archiveActivitiesForGoals(goalIds: List<String>, ownerKey: String)

    @Query("UPDATE goal_activities SET isArchived = 1 WHERE id = :activityId AND ownerKey = :ownerKey")
    suspend fun archiveGoalActivityById(activityId: String, ownerKey: String)

    @Query("SELECT * FROM scheduled_activities WHERE ownerKey = :ownerKey ORDER BY date ASC, startTime ASC")
    fun observeAllScheduledActivities(ownerKey: String): Flow<List<ScheduledActivityEntity>>

    @Query("SELECT * FROM scheduled_activities WHERE ownerKey = :ownerKey ORDER BY date ASC, startTime ASC")
    suspend fun getAllScheduledActivitiesOnce(ownerKey: String): List<ScheduledActivityEntity>

    @Query("SELECT * FROM scheduled_activities WHERE id = :id AND ownerKey = :ownerKey")
    suspend fun getScheduledActivityById(id: String, ownerKey: String): ScheduledActivityEntity?

    @Query(
        """
        SELECT * FROM scheduled_activities
        WHERE ownerKey = :ownerKey
          AND activityId = :activityId
          AND date = :date
          AND startTime = :startTime
          AND endTime = :endTime
        LIMIT 1
        """
    )
    suspend fun getScheduledActivityBySlot(
        ownerKey: String,
        activityId: String,
        date: String,
        startTime: String,
        endTime: String
    ): ScheduledActivityEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertScheduledActivityIgnore(entity: ScheduledActivityEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScheduledActivity(entity: ScheduledActivityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScheduledActivities(entities: List<ScheduledActivityEntity>)

    @Query("UPDATE scheduled_activities SET startTime = :startTime, endTime = :endTime WHERE id = :id AND ownerKey = :ownerKey")
    suspend fun updateScheduledActivityTime(id: String, ownerKey: String, startTime: String, endTime: String)

    @Query("DELETE FROM scheduled_activities WHERE id = :id AND ownerKey = :ownerKey")
    suspend fun deleteScheduledActivityById(id: String, ownerKey: String)

    @Query("DELETE FROM scheduled_activities WHERE ownerKey = :ownerKey AND id IN (:ids)")
    suspend fun deleteScheduledActivitiesByIds(ids: List<String>, ownerKey: String)

    @Query("SELECT EXISTS(SELECT 1 FROM goal_seed_state WHERE ownerKey = :ownerKey)")
    suspend fun hasSeededDefaultGoals(ownerKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markDefaultGoalsSeeded(entity: GoalSeedStateEntity)
}

/**
 * Default in-memory GoalTreeDao used only by legacy unit-test constructors that pass an
 * InMemoryWellnessDao without a separate GoalTreeDao.
 */
class InMemoryGoalTreeDao : GoalTreeDao {
    private val goalNodesFlow = MutableStateFlow<List<GoalNodeEntity>>(emptyList())
    private val goalActivitiesFlow = MutableStateFlow<List<GoalActivityEntity>>(emptyList())
    private val scheduledActivitiesFlow = MutableStateFlow<List<ScheduledActivityEntity>>(emptyList())
    private val seededOwners = MutableStateFlow<Set<String>>(emptySet())

    override fun observeAllGoalNodes(ownerKey: String): Flow<List<GoalNodeEntity>> =
        goalNodesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }
                .sortedWith(compareBy({ it.level }, { it.sortOrder }))
        }

    override suspend fun getAllGoalNodesOnce(ownerKey: String): List<GoalNodeEntity> =
        goalNodesFlow.value
            .filter { it.ownerKey == ownerKey }
            .sortedWith(compareBy({ it.level }, { it.sortOrder }))

    override suspend fun getGoalNodeById(id: String, ownerKey: String): GoalNodeEntity? =
        goalNodesFlow.value.firstOrNull { it.id == id && it.ownerKey == ownerKey }

    override suspend fun countRootGoalNodes(ownerKey: String): Int =
        goalNodesFlow.value.count { it.ownerKey == ownerKey && it.parentGoalId == null }

    override suspend fun countChildGoalNodes(parentId: String, ownerKey: String): Int =
        goalNodesFlow.value.count { it.ownerKey == ownerKey && it.parentGoalId == parentId }

    override suspend fun upsertGoalNode(entity: GoalNodeEntity) {
        val byKey = goalNodesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[entity.ownerKey to entity.id] = entity
        goalNodesFlow.value = byKey.values.toList()
    }

    override suspend fun upsertGoalNodes(entities: List<GoalNodeEntity>) {
        val byKey = goalNodesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        entities.forEach { byKey[it.ownerKey to it.id] = it }
        goalNodesFlow.value = byKey.values.toList()
    }

    override suspend fun deleteGoalNodesByIds(ids: List<String>, ownerKey: String) {
        val idSet = ids.toSet()
        goalNodesFlow.value = goalNodesFlow.value.filterNot { it.ownerKey == ownerKey && it.id in idSet }
    }

    override fun observeActiveGoalActivities(ownerKey: String): Flow<List<GoalActivityEntity>> =
        goalActivitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey && !it.isArchived }.sortedBy { it.sortOrder }
        }

    override fun observeAllGoalActivities(ownerKey: String): Flow<List<GoalActivityEntity>> =
        goalActivitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder }
        }

    override suspend fun getAllGoalActivitiesOnce(ownerKey: String): List<GoalActivityEntity> =
        goalActivitiesFlow.value.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder }

    override suspend fun getGoalActivityById(id: String, ownerKey: String): GoalActivityEntity? =
        goalActivitiesFlow.value.firstOrNull { it.id == id && it.ownerKey == ownerKey }

    override suspend fun getActiveGoalActivitiesForGoalOnce(goalId: String, ownerKey: String): List<GoalActivityEntity> =
        goalActivitiesFlow.value.filter { it.ownerKey == ownerKey && it.goalId == goalId && !it.isArchived }
            .sortedBy { it.sortOrder }

    override suspend fun countAllGoalActivities(ownerKey: String): Int =
        goalActivitiesFlow.value.count { it.ownerKey == ownerKey }

    override suspend fun upsertGoalActivity(entity: GoalActivityEntity) {
        val byKey = goalActivitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[entity.ownerKey to entity.id] = entity
        goalActivitiesFlow.value = byKey.values.toList()
    }

    override suspend fun upsertGoalActivities(entities: List<GoalActivityEntity>) {
        val byKey = goalActivitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        entities.forEach { byKey[it.ownerKey to it.id] = it }
        goalActivitiesFlow.value = byKey.values.toList()
    }

    override suspend fun deleteGoalActivitiesByIds(ids: List<String>, ownerKey: String) {
        val idSet = ids.toSet()
        goalActivitiesFlow.value = goalActivitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id in idSet }
    }

    override suspend fun archiveActivitiesForGoals(goalIds: List<String>, ownerKey: String) {
        val idSet = goalIds.toSet()
        goalActivitiesFlow.value = goalActivitiesFlow.value.map { act ->
            if (act.ownerKey == ownerKey && act.goalId in idSet) act.copy(isArchived = true) else act
        }
    }

    override suspend fun archiveGoalActivityById(activityId: String, ownerKey: String) {
        goalActivitiesFlow.value = goalActivitiesFlow.value.map { act ->
            if (act.ownerKey == ownerKey && act.id == activityId) act.copy(isArchived = true) else act
        }
    }

    override fun observeAllScheduledActivities(ownerKey: String): Flow<List<ScheduledActivityEntity>> =
        scheduledActivitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }.sortedWith(compareBy({ it.date }, { it.startTime }))
        }

    override suspend fun getAllScheduledActivitiesOnce(ownerKey: String): List<ScheduledActivityEntity> =
        scheduledActivitiesFlow.value
            .filter { it.ownerKey == ownerKey }
            .sortedWith(compareBy({ it.date }, { it.startTime }))

    override suspend fun getScheduledActivityById(id: String, ownerKey: String): ScheduledActivityEntity? =
        scheduledActivitiesFlow.value.firstOrNull { it.id == id && it.ownerKey == ownerKey }

    override suspend fun getScheduledActivityBySlot(
        ownerKey: String,
        activityId: String,
        date: String,
        startTime: String,
        endTime: String
    ): ScheduledActivityEntity? =
        scheduledActivitiesFlow.value.firstOrNull {
            it.ownerKey == ownerKey &&
                it.activityId == activityId &&
                it.date == date &&
                it.startTime == startTime &&
                it.endTime == endTime
        }

    override suspend fun insertScheduledActivityIgnore(entity: ScheduledActivityEntity): Long {
        val current = scheduledActivitiesFlow.value
        val hasIdConflict = current.any { it.ownerKey == entity.ownerKey && it.id == entity.id }
        val hasSlotConflict = current.any {
            it.ownerKey == entity.ownerKey &&
                it.activityId == entity.activityId &&
                it.date == entity.date &&
                it.startTime == entity.startTime &&
                it.endTime == entity.endTime
        }
        if (hasIdConflict || hasSlotConflict) return -1L
        scheduledActivitiesFlow.value = current + entity
        return 1L
    }

    override suspend fun upsertScheduledActivity(entity: ScheduledActivityEntity) {
        val filtered = scheduledActivitiesFlow.value.filterNot {
            (it.ownerKey == entity.ownerKey && it.id == entity.id) ||
                (it.ownerKey == entity.ownerKey &&
                    it.activityId == entity.activityId &&
                    it.date == entity.date &&
                    it.startTime == entity.startTime &&
                    it.endTime == entity.endTime)
        }
        scheduledActivitiesFlow.value = filtered + entity
    }

    override suspend fun upsertScheduledActivities(entities: List<ScheduledActivityEntity>) {
        var list = scheduledActivitiesFlow.value
        entities.forEach { entity ->
            list = list.filterNot {
                (it.ownerKey == entity.ownerKey && it.id == entity.id) ||
                    (it.ownerKey == entity.ownerKey &&
                        it.activityId == entity.activityId &&
                        it.date == entity.date &&
                        it.startTime == entity.startTime &&
                        it.endTime == entity.endTime)
            } + entity
        }
        scheduledActivitiesFlow.value = list
    }

    override suspend fun updateScheduledActivityTime(id: String, ownerKey: String, startTime: String, endTime: String) {
        scheduledActivitiesFlow.value = scheduledActivitiesFlow.value.map { sa ->
            if (sa.ownerKey == ownerKey && sa.id == id) sa.copy(startTime = startTime, endTime = endTime) else sa
        }
    }

    override suspend fun deleteScheduledActivityById(id: String, ownerKey: String) {
        scheduledActivitiesFlow.value = scheduledActivitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id == id }
    }

    override suspend fun deleteScheduledActivitiesByIds(ids: List<String>, ownerKey: String) {
        val idSet = ids.toSet()
        scheduledActivitiesFlow.value = scheduledActivitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id in idSet }
    }

    override suspend fun hasSeededDefaultGoals(ownerKey: String): Boolean =
        ownerKey in seededOwners.value

    override suspend fun markDefaultGoalsSeeded(entity: GoalSeedStateEntity) {
        seededOwners.value = seededOwners.value + entity.ownerKey
    }
}
