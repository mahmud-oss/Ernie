package com.example.todo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.todo.data.AppDatabase
import com.example.todo.data.DailyCompletion
import com.example.todo.data.DailyTask
import com.example.todo.data.Task
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DailyItem(val task: DailyTask, val done: Boolean)

data class DayState(
    val date: LocalDate,
    val daily: List<DailyItem>,
    val tasks: List<Task>,
)

class TaskViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).taskDao()

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today

    // A fresh process always starts on today.
    private val selected = MutableStateFlow(LocalDate.now())

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<DayState> = selected.flatMapLatest { date ->
        val day = date.toEpochDay()
        combine(
            dao.observeDaily(day),
            dao.observeCompletedIds(day),
            dao.observeTasks(day),
        ) { daily, doneIds, tasks ->
            val done = doneIds.toSet()
            DayState(date, daily.map { DailyItem(it, it.id in done) }, tasks)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DayState(selected.value, emptyList(), emptyList()),
    )

    // --- navigation ---

    fun goTo(date: LocalDate) { selected.value = date }
    fun shift(days: Long) { selected.value = selected.value.plusDays(days) }
    fun goToToday() { selected.value = LocalDate.now(); _today.value = LocalDate.now() }

    /** Call when the app returns to the foreground; handles the day rolling over. */
    fun refreshToday() {
        val now = LocalDate.now()
        val old = _today.value
        if (now != old) {
            _today.value = now
            if (selected.value == old) selected.value = now
        }
    }

    // --- add ---

    fun add(title: String, daily: Boolean) {
        val t = title.trim()
        if (t.isEmpty()) return
        val day = selected.value.toEpochDay()
        viewModelScope.launch {
            if (daily) dao.insertDaily(DailyTask(title = t, startDate = day))
            else dao.insert(Task(title = t, date = day))
        }
    }

    // --- date-specific tasks ---

    fun toggle(task: Task) = viewModelScope.launch { dao.update(task.copy(isDone = !task.isDone)) }

    fun rename(task: Task, title: String) {
        val t = title.trim()
        if (t.isNotEmpty()) viewModelScope.launch { dao.update(task.copy(title = t)) }
    }

    fun delete(task: Task) = viewModelScope.launch { dao.delete(task) }

    fun clearCompleted() = viewModelScope.launch { dao.clearCompleted(selected.value.toEpochDay()) }

    // --- daily tasks ---

    fun toggle(item: DailyItem) {
        val day = selected.value.toEpochDay()
        viewModelScope.launch {
            if (item.done) dao.deleteCompletion(item.task.id, day)
            else dao.insertCompletion(DailyCompletion(item.task.id, day))
        }
    }

    fun rename(item: DailyItem, title: String) {
        val t = title.trim()
        if (t.isNotEmpty()) viewModelScope.launch { dao.updateDaily(item.task.copy(title = t)) }
    }

    /** Removes the daily task and its completion history on every day. */
    fun delete(item: DailyItem) = viewModelScope.launch { dao.deleteDaily(item.task) }
}
