package com.example.todo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.Phase
import com.example.todo.PomodoroViewModel
import com.example.todo.TimerSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How far a horizontal drag must travel before it counts as a phase swipe. */
private val SWIPE_THRESHOLD = 48.dp

/** Days shown in the focus strip; one square each, sized to fit without scrolling. */
private const val HEATMAP_DAYS = 30

private val HEATMAP_SHAPE = RoundedCornerShape(2.dp)

private val heatmapDateFormat: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())

/**
 * Fixed greens rather than theme colours: the point of a contribution graph is
 * that darker always means more, independent of the surrounding palette.
 */
@Composable
private fun heatColor(count: Int): Color = when {
    count <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
    count <= 2 -> Color(0xFF9BE9A8)
    count <= 4 -> Color(0xFF40C463)
    count <= 6 -> Color(0xFF30A14E)
    else -> Color(0xFF216E39)
}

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
    val history by vm.history.collectAsStateWithLifecycle()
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
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        ) {
            PhaseDial(
                phase = state.phase,
                clock = clock,
                progress = progress,
                minutes = config.minutesFor(state.phase),
                running = state.running,
                dotsFilled = inCycle,
                dotsTotal = cycleLength,
                onToggle = { if (state.running) vm.pause() else onStart() },
                onReset = vm::reset,
                onSwipe = { forward -> vm.cycle(forward) },
            )

            GestureHint(running = state.running)

            FocusHeatmap(history = history)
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
 * The whole timer in one ring, driven entirely by gestures: tap to start or
 * pause, long-press to reset, swipe sideways to change phase. Swipes are
 * ignored while running so a stray one can't discard a live session.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhaseDial(
    phase: Phase,
    clock: String,
    progress: Float,
    minutes: Int,
    running: Boolean,
    dotsFilled: Int,
    dotsTotal: Int,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onSwipe: (forward: Boolean) -> Unit,
) {
    val accent = ringColor(phase)
    // Swipe is the only control without a touch equivalent for screen readers,
    // so it is also exposed as explicit accessibility actions.
    val swipeActions = if (running) emptyList() else listOf(
        CustomAccessibilityAction("Next phase") { onSwipe(true); true },
        CustomAccessibilityAction("Previous phase") { onSwipe(false); true },
    )

    Box(
        modifier = Modifier
            .size(280.dp)
            .clip(CircleShape)
            .combinedClickable(
                onClick = onToggle,
                onLongClick = onReset,
                onClickLabel = if (running) "Pause timer" else "Start timer",
                onLongClickLabel = "Reset timer",
            )
            .pointerInput(running) {
                if (running) return@pointerInput
                val threshold = SWIPE_THRESHOLD.toPx()
                var travelled = 0f
                detectHorizontalDragGestures(
                    onDragStart = { travelled = 0f },
                    onDragEnd = {
                        if (travelled <= -threshold) onSwipe(true)
                        else if (travelled >= threshold) onSwipe(false)
                    },
                    onHorizontalDrag = { _, delta -> travelled += delta },
                )
            }
            .semantics { customActions = swipeActions },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxSize(),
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
            )
            Text(clock, fontSize = 64.sp, style = MaterialTheme.typography.displayMedium)
            Text(
                text = "$minutes min",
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

/** Spells the gestures out while idle, then recedes once the timer is running. */
@Composable
private fun GestureHint(running: Boolean) {
    val alpha by animateFloatAsState(if (running) 0.4f else 1f, label = "hintAlpha")
    Text(
        text = if (running) {
            "Tap to pause"
        } else {
            "Tap to start · swipe to change phase · hold to reset"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.alpha(alpha),
    )
}

/**
 * One square per day for the recent past, oldest on the left and today on the
 * right, outlined. Tapping a square reports that day.
 */
@Composable
private fun FocusHeatmap(history: Map<Long, Int>) {
    val today = remember { LocalDate.now() }
    val days = remember(today) {
        (HEATMAP_DAYS - 1 downTo 0).map { today.minusDays(it.toLong()) }
    }
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    val total = days.sumOf { history[it.toEpochDay()] ?: 0 }
    val outline = MaterialTheme.colorScheme.onSurface

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEach { date ->
                val count = history[date.toEpochDay()] ?: 0
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(HEATMAP_SHAPE)
                        .background(heatColor(count))
                        .then(
                            if (date == today) Modifier.border(1.dp, outline, HEATMAP_SHAPE)
                            else Modifier,
                        )
                        .clickable { selected = date },
                )
            }
        }

        val caption = selected?.let {
            val n = history[it.toEpochDay()] ?: 0
            "${it.format(heatmapDateFormat)} · $n ${if (n == 1) "session" else "sessions"}"
        } ?: "$total focus sessions in the last $HEATMAP_DAYS days"

        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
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
            textAlign = TextAlign.Center,
            modifier = Modifier.size(width = 32.dp, height = 24.dp),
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
