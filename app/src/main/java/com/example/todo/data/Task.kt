package com.example.todo.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** A to-do that belongs to one specific date. [date] is a LocalDate epoch day. */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val date: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A to-do that repeats every day, starting from [startDate] (epoch day). */
@Entity(tableName = "daily_tasks")
data class DailyTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val startDate: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A row exists when the daily task [taskId] was completed on [date] (epoch day). */
@Entity(
    tableName = "daily_completions",
    primaryKeys = ["taskId", "date"],
    foreignKeys = [
        ForeignKey(
            entity = DailyTask::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DailyCompletion(
    val taskId: Long,
    val date: Long,
)
