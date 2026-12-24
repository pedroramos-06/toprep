package app.toprep.data.local

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Cross-kind sync queries. Rows in [SyncState.PENDING] include tombstones so deletions
 * are pushed to the remote, while reads in the aggregate DAOs filter tombstones by default.
 */
@Dao
interface SyncStateDao {
    @Query("SELECT * FROM custom_exercises WHERE sync_state = :state ORDER BY id")
    suspend fun customExercisesInState(state: SyncState): List<CustomExerciseEntity>

    @Query("SELECT * FROM routines WHERE sync_state = :state ORDER BY id")
    suspend fun routinesInState(state: SyncState): List<RoutineEntity>

    @Query("SELECT * FROM sessions WHERE sync_state = :state ORDER BY id")
    suspend fun sessionsInState(state: SyncState): List<SessionEntity>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM custom_exercises WHERE sync_state = 'PENDING') OR " +
            "EXISTS(SELECT 1 FROM routines WHERE sync_state = 'PENDING') OR " +
            "EXISTS(SELECT 1 FROM sessions WHERE sync_state = 'PENDING')",
    )
    fun observeHasPending(): Flow<Boolean>

    @Query("UPDATE custom_exercises SET sync_state = :state WHERE id = :id")
    suspend fun setCustomExerciseState(
        id: String,
        state: SyncState,
    ): Int

    @Query("UPDATE routines SET sync_state = :state WHERE id = :id")
    suspend fun setRoutineState(
        id: String,
        state: SyncState,
    ): Int

    @Query("UPDATE sessions SET sync_state = :state WHERE id = :id")
    suspend fun setSessionState(
        id: String,
        state: SyncState,
    ): Int
}
