package com.example.todo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.Phase
import com.example.todo.PomodoroViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(vm: PomodoroViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
    val progress = 1f - state.remainingMs.toFloat() / state.phase.millis

    Scaffold(topBar = { TopAppBar(title = { Text("Pomodoro") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Phase.entries.forEach {
                    FilterChip(
                        selected = state.phase == it,
                        onClick = { vm.select(it) },
                        label = { Text(it.label) },
                    )
                }
            }

            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(280.dp),
                    strokeWidth = 10.dp,
                )
                Text(clock, fontSize = 64.sp, style = MaterialTheme.typography.displayMedium)
            }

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
}
