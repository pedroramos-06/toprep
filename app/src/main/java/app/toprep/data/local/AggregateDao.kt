package app.toprep.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface CustomExerciseDao {
    @Query("SELECT * FROM custom_exercises WHERE deleted_at IS NULL ORDER BY id")
    fun observeActive(): Flow<List<CustomExerciseEntity>>

    @Query("SELECT * FROM custom_exercises WHERE id = :id AND deleted_at IS NULL")
    suspend fun activeById(id: String): CustomExerciseEntity?

    @Query("SELECT * FROM custom_exercises WHERE id = :id")
    suspend fun byIdIncludingDeleted(id: String): CustomExerciseEntity?

    @Upsert
    suspend fun upsert(entity: CustomExerciseEntity)

    @Query("DELETE FROM custom_exercises")
    suspend fun deleteAll()

    @Query(
        "UPDATE custom_exercises SET deleted_at = :deletedAt, updated_at = :deletedAt, " +
            "updated_by = :updatedBy, sync_state = 'PENDING' WHERE id = :id",
    )
    suspend fun markTombstone(
        id: String,
        deletedAt: Instant,
        updatedBy: String,
    ): Int
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines WHERE deleted_at IS NULL ORDER BY id")
    fun observeActive(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines WHERE id = :id AND deleted_at IS NULL")
    suspend fun activeById(id: String): RoutineEntity?

    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun byIdIncludingDeleted(id: String): RoutineEntity?

    @Upsert
    suspend fun upsert(entity: RoutineEntity)

    @Query("DELETE FROM routines")
    suspend fun deleteAll()

    @Query(
        "UPDATE routines SET deleted_at = :deletedAt, updated_at = :deletedAt, " +
            "updated_by = :updatedBy, sync_state = 'PENDING' WHERE id = :id",
    )
    suspend fun markTombstone(
        id: String,
        deletedAt: Instant,
        updatedBy: String,
    ): Int
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE deleted_at IS NULL ORDER BY id")
    fun observeActive(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id AND deleted_at IS NULL")
    suspend fun activeById(id: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun byIdIncludingDeleted(id: String): SessionEntity?

    @Upsert
    suspend fun upsert(entity: SessionEntity)

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()

    @Query(
        "UPDATE sessions SET deleted_at = :deletedAt, updated_at = :deletedAt, " +
            "updated_by = :updatedBy, sync_state = 'PENDING' WHERE id = :id",
    )
    suspend fun markTombstone(
        id: String,
        deletedAt: Instant,
        updatedBy: String,
    ): Int
}
