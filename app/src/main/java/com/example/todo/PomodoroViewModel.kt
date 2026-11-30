package com.example.todo

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Phase(val label: String, val minutes: Long) {
    Focus("Focus", 25),
    ShortBreak("Short break", 5),
    LongBreak("Long break", 15);

    val millis: Long get() = minutes * 60_000
}

data class TimerState(
    val phase: Phase = Phase.Focus,
    val remainingMs: Long = Phase.Focus.millis,
    val running: Boolean = false,
    val completedFocus: Int = 0,
)

/** Every Nth focus session is followed by a long break. */
private const val SESSIONS_BEFORE_LONG_BREAK = 4

class PomodoroViewModel(private val app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(TimerState())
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
        _state.update { it.copy(running = false, remainingMs = it.phase.millis) }
    }

    fun select(phase: Phase) {
        stop()
        _state.update { it.copy(phase = phase, remainingMs = phase.millis, running = false) }
    }

    fun skip() {
        stop()
        advance(countFocus = false)
    }

    private fun stop() {
        ticker?.cancel()
        ticker = null
        TimerAlarm.cancel(app)
    }

    private fun advance(countFocus: Boolean) {
        _state.update { s ->
            val done = if (countFocus && s.phase == Phase.Focus) s.completedFocus + 1 else s.completedFocus
            val next = when (s.phase) {
                Phase.Focus ->
                    if (done > 0 && done % SESSIONS_BEFORE_LONG_BREAK == 0) Phase.LongBreak
                    else Phase.ShortBreak
                else -> Phase.Focus
            }
            TimerState(phase = next, remainingMs = next.millis, running = false, completedFocus = done)
        }
    }
}
