package com.example.todo

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.todo.data.AppDatabase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class Phase(val label: String) {
    Focus("Focus"),
    ShortBreak("Short break"),
    LongBreak("Long break"),
}

/** User-chosen lengths, in minutes. Persisted so they survive a restart. */
data class TimerSettings(
    val focusMin: Int = 25,
    val shortBreakMin: Int = 5,
    val longBreakMin: Int = 15,
    val sessionsBeforeLongBreak: Int = 4,
) {
    fun minutesFor(phase: Phase): Int = when (phase) {
        Phase.Focus -> focusMin
        Phase.ShortBreak -> shortBreakMin
        Phase.LongBreak -> longBreakMin
    }

    fun millisFor(phase: Phase): Long = minutesFor(phase) * 60_000L

    /** Keeps hand-entered values inside ranges the timer can actually honour. */
    fun sanitised() = TimerSettings(
        focusMin = focusMin.coerceIn(MIN_MINUTES, MAX_MINUTES),
        shortBreakMin = shortBreakMin.coerceIn(MIN_MINUTES, MAX_MINUTES),
        longBreakMin = longBreakMin.coerceIn(MIN_MINUTES, MAX_MINUTES),
        sessionsBeforeLongBreak = sessionsBeforeLongBreak.coerceIn(MIN_SESSIONS, MAX_SESSIONS),
    )

    companion object {
        const val MIN_MINUTES = 1
        const val MAX_MINUTES = 120
        const val MIN_SESSIONS = 2
        const val MAX_SESSIONS = 8
    }
}

data class TimerState(
    val phase: Phase = Phase.Focus,
    val remainingMs: Long = 0,
    /** Length of the current phase, captured when it started. */
    val totalMs: Long = 0,
    val running: Boolean = false,
    val completedFocus: Int = 0,
)

class PomodoroViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("pomodoro", Context.MODE_PRIVATE)
    private val focusDao = AppDatabase.get(app).focusDao()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<TimerSettings> = _settings.asStateFlow()

    /** Finished focus sessions per epoch day, for the heat map. */
    val history: StateFlow<Map<Long, Int>> =
        focusDao.observeSince(LocalDate.now().minusDays(HISTORY_DAYS).toEpochDay())
            .map { days -> days.associate { it.date to it.count } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _state = MutableStateFlow(
        _settings.value.let {
            TimerState(remainingMs = it.millisFor(Phase.Focus), totalMs = it.millisFor(Phase.Focus))
        },
    )
    val state: StateFlow<TimerState> = _state.asStateFlow()

    // The countdown is derived from a fixed end time, so it stays correct
    // even when the UI is paused in the background.
    private var endAt = 0L
    private var ticker: Job? = null

    fun start() {
        val s = _state.value
        if (s.running) return
        endAt = SystemClock.elapsedRealtime() + s.remainingMs
        _state.value = s.copy(running = true)
        TimerAlarm.schedule(app, endAt, s.phase)
        ticker = viewModelScope.launch {
            while (true) {
                val left = endAt - SystemClock.elapsedRealtime()
                if (left <= 0) {
                    // The alarm posts the "time's up" notification; just move on.
                    if (_state.value.phase == Phase.Focus) {
                        focusDao.increment(LocalDate.now().toEpochDay())
                    }
                    advance(countFocus = true)
                    break
                }
                _state.update { it.copy(remainingMs = left) }
                delay(250)
            }
        }
    }

    fun pause() {
        val s = _state.value
        if (!s.running) return
        stop()
        _state.value = s.copy(
            running = false,
            remainingMs = (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0),
        )
    }

    fun reset() {
        stop()
        _state.update {
            val total = _settings.value.millisFor(it.phase)
            it.copy(running = false, remainingMs = total, totalMs = total)
        }
    }

    fun select(phase: Phase) {
        stop()
        val total = _settings.value.millisFor(phase)
        _state.update { it.copy(phase = phase, remainingMs = total, totalMs = total, running = false) }
    }

    /**
     * Steps through Focus -> Short break -> Long break, wrapping at either end.
     * Ignored while running, so a stray swipe can't discard a live session.
     */
    fun cycle(forward: Boolean = true) {
        if (_state.value.running) return
        val entries = Phase.entries
        val step = if (forward) 1 else entries.size - 1
        select(entries[(_state.value.phase.ordinal + step) % entries.size])
    }

    fun skip() {
        stop()
        advance(countFocus = false)
    }

    fun updateSettings(new: TimerSettings) {
        val clean = new.sanitised()
        _settings.value = clean
        prefs.edit()
            .putInt(KEY_FOCUS, clean.focusMin)
            .putInt(KEY_SHORT, clean.shortBreakMin)
            .putInt(KEY_LONG, clean.longBreakMin)
            .putInt(KEY_SESSIONS, clean.sessionsBeforeLongBreak)
            .apply()
        // A running countdown keeps its original length; an idle one picks up
        // the new duration straight away so the change is visible.
        if (!_state.value.running) {
            _state.update {
                val total = clean.millisFor(it.phase)
                it.copy(remainingMs = total, totalMs = total)
            }
        }
    }

    private fun loadSettings() = TimerSettings(
        focusMin = prefs.getInt(KEY_FOCUS, 25),
        shortBreakMin = prefs.getInt(KEY_SHORT, 5),
        longBreakMin = prefs.getInt(KEY_LONG, 15),
        sessionsBeforeLongBreak = prefs.getInt(KEY_SESSIONS, 4),
    ).sanitised()

    private fun stop() {
        ticker?.cancel()
        ticker = null
        TimerAlarm.cancel(app)
    }

    private fun advance(countFocus: Boolean) {
        val config = _settings.value
        _state.update { s ->
            val done =
                if (countFocus && s.phase == Phase.Focus) s.completedFocus + 1 else s.completedFocus
            val next = when (s.phase) {
                Phase.Focus ->
                    if (done > 0 && done % config.sessionsBeforeLongBreak == 0) Phase.LongBreak
                    else Phase.ShortBreak
                else -> Phase.Focus
            }
            val total = config.millisFor(next)
            TimerState(
                phase = next,
                remainingMs = total,
                totalMs = total,
                running = false,
                completedFocus = done,
            )
        }
    }

    private companion object {
        /** Matches the span of squares the timer screen draws. */
        const val HISTORY_DAYS = 30L
        const val KEY_FOCUS = "focusMin"
        const val KEY_SHORT = "shortBreakMin"
        const val KEY_LONG = "longBreakMin"
        const val KEY_SESSIONS = "sessionsBeforeLongBreak"
    }
}
