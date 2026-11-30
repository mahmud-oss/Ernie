package com.example.todo.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    // Date-specific tasks
    @Query("SELECT * FROM tasks WHERE date = :date ORDER BY isDone ASC, createdAt DESC")
    fun observeTasks(date: Long): Flow<List<Task>>

    @Insert
    suspend fun insert(task: Task)

    @Update
    suspend fun update(task: Task)

    @Delete
    suspend fun delete(task: Task)

    @Query("DELETE FROM tasks WHERE date = :date AND isDone = 1")
    suspend fun clearCompleted(date: Long)

    // Daily (recurring) tasks
    @Query("SELECT * FROM daily_tasks WHERE startDate <= :date ORDER BY createdAt ASC")
    fun observeDaily(date: Long): Flow<List<DailyTask>>

    @Query("SELECT taskId FROM daily_completions WHERE date = :date")
    fun observeCompletedIds(date: Long): Flow<List<Long>>

    @Insert
    suspend fun insertDaily(task: DailyTask)

    @Update
    suspend fun updateDaily(task: DailyTask)

    @Delete
    suspend fun deleteDaily(task: DailyTask)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCompletion(completion: DailyCompletion)

    @Query("DELETE FROM daily_completions WHERE taskId = :taskId AND date = :date")
    suspend fun deleteCompletion(taskId: Long, date: Long)
}
