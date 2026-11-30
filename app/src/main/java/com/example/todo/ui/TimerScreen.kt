package com.example.todo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.Phase
import com.example.todo.PomodoroViewModel
import com.example.todo.TimerSettings

/** Each phase gets its own ring colour so the mode is readable at a glance. */
@Composable
private fun ringColor(phase: Phase): Color = when (phase) {
    Phase.Focus -> MaterialTheme.colorScheme.primary
    Phase.ShortBreak -> MaterialTheme.colorScheme.tertiary
    Phase.LongBreak -> MaterialTheme.colorScheme.secondary
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(vm: PomodoroViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val config by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingSettings by remember { mutableStateOf(false) }

    // Keep the screen awake while a session is running.
    val view = LocalView.current
    DisposableEffect(state.running) {
        view.keepScreenOn = state.running
        onDispose { view.keepScreenOn = false }
    }

    // Android 13+ needs permission to show the "time's up" notification.
    // The timer starts either way; without permission you just won't get the alert.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.start()
    }
    val onStart = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.start()
    }

    val totalSeconds = (state.remainingMs + 999) / 1000
    val clock = "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    val progress =
        if (state.totalMs <= 0) 0f else 1f - state.remainingMs.toFloat() / state.totalMs

    // Focus sessions finished so far in the run-up to the next long break.
    val cycleLength = config.sessionsBeforeLongBreak
    val inCycle = when {
        state.phase == Phase.LongBreak -> cycleLength
        else -> state.completedFocus % cycleLength
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pomodoro") },
                actions = {
                    IconButton(onClick = { editingSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Timer settings")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
        ) {
            PhaseDial(
                phase = state.phase,
                clock = clock,
                progress = progress,
                minutes = config.minutesFor(state.phase),
                dotsFilled = inCycle,
                dotsTotal = cycleLength,
                // Cycling restarts the countdown, so it is only offered while idle.
                onCycle = if (state.running) null else vm::cycle,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::reset) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset")
                }
                FilledIconButton(
                    onClick = { if (state.running) vm.pause() else onStart() },
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(
                        if (state.running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.running) "Pause" else "Start",
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = vm::skip) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Skip to next phase")
                }
            }

            Text(
                "Focus sessions completed: ${state.completedFocus}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (editingSettings) {
        SettingsDialog(
            current = config,
            onDismiss = { editingSettings = false },
            onSave = {
                vm.updateSettings(it)
                editingSettings = false
            },
        )
    }
}

/**
 * The whole timer in one ring: phase name, countdown, and progress towards the
 * next long break. [onCycle] being null means phase switching is unavailable.
 */
@Composable
private fun PhaseDial(
    phase: Phase,
    clock: String,
    progress: Float,
    minutes: Int,
    dotsFilled: Int,
    dotsTotal: Int,
    onCycle: (() -> Unit)?,
) {
    val accent = ringColor(phase)
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(280.dp),
            strokeWidth = 10.dp,
            color = accent,
            trackColor = accent.copy(alpha = 0.18f),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = phase.label.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .then(if (onCycle != null) Modifier.clickable(onClick = onCycle) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
            Text(clock, fontSize = 64.sp, style = MaterialTheme.typography.displayMedium)
            Text(
                text = if (onCycle != null) "$minutes min · tap to change" else "$minutes min",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                repeat(dotsTotal) { index ->
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index < dotsFilled) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    current: TimerSettings,
    onDismiss: () -> Unit,
    onSave: (TimerSettings) -> Unit,
) {
    var draft by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Timer settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StepperRow(
                    label = "Focus",
                    value = draft.focusMin,
                    suffix = "min",
                    range = TimerSettings.MIN_MINUTES..TimerSettings.MAX_MINUTES,
                    onChange = { draft = draft.copy(focusMin = it) },
                )
                StepperRow(
                    label = "Short break",
                    value = draft.shortBreakMin,
                    suffix = "min",
                    range = TimerSettings.MIN_MINUTES..TimerSettings.MAX_MINUTES,
                    onChange = { draft = draft.copy(shortBreakMin = it) },
                )
                StepperRow(
                    label = "Long break",
                    value = draft.longBreakMin,
                    suffix = "min",
                    range = TimerSettings.MIN_MINUTES..TimerSettings.MAX_MINUTES,
                    onChange = { draft = draft.copy(longBreakMin = it) },
                )
                StepperRow(
                    label = "Long break after",
                    value = draft.sessionsBeforeLongBreak,
                    suffix = "sessions",
                    range = TimerSettings.MIN_SESSIONS..TimerSettings.MAX_SESSIONS,
                    onChange = { draft = draft.copy(sessionsBeforeLongBreak = it) },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    suffix: String,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = { onChange(value - 1) }, enabled = value > range.first) {
            Icon(Icons.Filled.Remove, contentDescription = "Decrease $label")
        }
        Text(
            text = "$value",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.size(width = 32.dp, height = 24.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = { onChange(value + 1) }, enabled = value < range.last) {
            Icon(Icons.Filled.Add, contentDescription = "Increase $label")
        }
        Text(
            suffix,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
