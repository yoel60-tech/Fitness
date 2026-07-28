package com.fitness.core.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MealDao {

    @Query(
        """
        SELECT * FROM meal_entries
        WHERE userId = :userId AND deleted = 0
          AND eatenAtMillis >= :fromMillis AND eatenAtMillis < :toMillis
        ORDER BY eatenAtMillis ASC
        """
    )
    fun observeEntriesBetween(userId: String, fromMillis: Long, toMillis: Long): Flow<List<MealEntryEntity>>

    @Query("SELECT * FROM meal_entries WHERE id = :id")
    suspend fun getEntry(id: String): MealEntryEntity?

    @Query("SELECT * FROM meal_items WHERE entryId = :entryId")
    fun observeItems(entryId: String): Flow<List<MealItemEntity>>

    @Query("SELECT * FROM meal_items WHERE entryId = :entryId")
    suspend fun getItems(entryId: String): List<MealItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entry: MealEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<MealItemEntity>)

    @Query("DELETE FROM meal_items WHERE entryId = :entryId")
    suspend fun clearItems(entryId: String)

    /** Replacing the breakdown wholesale keeps the rows consistent with the total. */
    @Transaction
    suspend fun saveEntryWithItems(entry: MealEntryEntity, items: List<MealItemEntity>) {
        upsertEntry(entry)
        clearItems(entry.id)
        upsertItems(items)
    }

    /** Tombstone rather than a hard delete, so the outbox can still push it up. */
    @Query("UPDATE meal_entries SET deleted = 1, pendingSync = 1 WHERE id = :id")
    suspend fun markDeleted(id: String)

    @Query("DELETE FROM meal_entries WHERE id = :id")
    suspend fun purge(id: String)

    @Query("UPDATE meal_entries SET pendingSync = 0 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query(
        """
        SELECT eatenAtMillis, totalCalories, totalProteinG FROM meal_entries
        WHERE userId = :userId AND deleted = 0
          AND eatenAtMillis >= :fromMillis AND eatenAtMillis < :toMillis
        """
    )
    fun observeTotalsBetween(userId: String, fromMillis: Long, toMillis: Long): Flow<List<DailyTotalRow>>
}

/** Raw rows for the trend charts; bucketed into days in the repository. */
data class DailyTotalRow(
    val eatenAtMillis: Long,
    val totalCalories: Int,
    val totalProteinG: Double,
)

@Dao
interface SavedMealDao {

    @Query("SELECT * FROM saved_meals ORDER BY name ASC")
    fun observeAll(): Flow<List<SavedMealEntity>>

    @Query("SELECT * FROM saved_meals WHERE barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(barcode: String): SavedMealEntity?

    @Query("SELECT * FROM saved_meals WHERE id = :id")
    suspend fun get(id: String): SavedMealEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meal: SavedMealEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(meals: List<SavedMealEntity>)

    @Query("DELETE FROM saved_meals WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM saved_meals")
    suspend fun clear()
}

@Dao
interface ProfileDao {

    @Query("SELECT * FROM profiles WHERE id = :id")
    fun observe(id: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity)
}

@Dao
interface OutboxDao {

    @Query("SELECT * FROM outbox ORDER BY createdAtMillis ASC")
    suspend fun pending(): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox")
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: OutboxEntity)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun remove(id: String)

    @Query("UPDATE outbox SET attempts = attempts + 1 WHERE id = :id")
    suspend fun recordAttempt(id: String)
}
