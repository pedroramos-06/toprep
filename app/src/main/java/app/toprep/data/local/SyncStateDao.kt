package app.toprep.data.local

import androidx.room.Dao
import androidx.room.Query
import app.toprep.domain.sync.LocalSyncState
import kotlinx.coroutines.flow.Flow

/**
 * Cross-kind sync queries. Rows in [LocalSyncState.PENDING] include tombstones so deletions
 * are pushed to the remote, while reads in the aggregate DAOs filter tombstones by default.
 */
@Dao
interface SyncStateDao {
    @Query("SELECT * FROM custom_exercises WHERE sync_state = :state ORDER BY id")
    suspend fun customExercisesInState(state: LocalSyncState): List<CustomExerciseEntity>

    @Query("SELECT * FROM routines WHERE sync_state = :state ORDER BY id")
    suspend fun routinesInState(state: LocalSyncState): List<RoutineEntity>

    @Query("SELECT * FROM sessions WHERE sync_state = :state ORDER BY id")
    suspend fun sessionsInState(state: LocalSyncState): List<SessionEntity>

    @Query("SELECT * FROM custom_exercises ORDER BY id")
    suspend fun allCustomExercises(): List<CustomExerciseEntity>

    @Query("SELECT * FROM routines ORDER BY id")
    suspend fun allRoutines(): List<RoutineEntity>

    @Query("SELECT * FROM sessions ORDER BY id")
    suspend fun allSessions(): List<SessionEntity>

    @Query("SELECT * FROM custom_exercises WHERE id IN (:ids) ORDER BY id")
    suspend fun customExercisesByIds(ids: List<String>): List<CustomExerciseEntity>

    @Query("SELECT * FROM routines WHERE id IN (:ids) ORDER BY id")
    suspend fun routinesByIds(ids: List<String>): List<RoutineEntity>

    @Query("SELECT * FROM sessions WHERE id IN (:ids) ORDER BY id")
    suspend fun sessionsByIds(ids: List<String>): List<SessionEntity>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM custom_exercises WHERE sync_state = :state) OR " +
            "EXISTS(SELECT 1 FROM routines WHERE sync_state = :state) OR " +
            "EXISTS(SELECT 1 FROM sessions WHERE sync_state = :state)",
    )
    fun observeHasPending(state: LocalSyncState): Flow<Boolean>

    @Query("UPDATE custom_exercises SET sync_state = :state WHERE id = :id")
    suspend fun setCustomExerciseState(
        id: String,
        state: LocalSyncState,
    ): Int

    @Query("UPDATE routines SET sync_state = :state WHERE id = :id")
    suspend fun setRoutineState(
        id: String,
        state: LocalSyncState,
    ): Int

    @Query("UPDATE sessions SET sync_state = :state WHERE id = :id")
    suspend fun setSessionState(
        id: String,
        state: LocalSyncState,
    ): Int
}
