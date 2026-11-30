package com.example.todo.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** How many focus sessions were finished on [date] (a LocalDate epoch day). */
@Entity(tableName = "focus_days")
data class FocusDay(
    @PrimaryKey val date: Long,
    val count: Int,
)

@Dao
interface FocusDao {
    @Query("SELECT * FROM focus_days WHERE date >= :from ORDER BY date ASC")
    fun observeSince(from: Long): Flow<List<FocusDay>>

    @Query("SELECT count FROM focus_days WHERE date = :date")
    suspend fun countOn(date: Long): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(day: FocusDay)

    /**
     * Adds one session to [date]. Read-then-write rather than an UPSERT, because
     * SQLite's ON CONFLICT DO UPDATE needs API 30 and minSdk here is 26.
     */
    @Transaction
    suspend fun increment(date: Long) {
        put(FocusDay(date, (countOn(date) ?: 0) + 1))
    }
}
