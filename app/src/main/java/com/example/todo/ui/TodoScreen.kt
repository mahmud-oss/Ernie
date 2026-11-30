package com.example.todo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.todo.TaskViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private class EditTarget(val initial: String, val onSave: (String) -> Unit)

private val dateFormat: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault())

private fun dayTitle(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(vm: TaskViewModel) {
    val day by vm.state.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var picking by remember { mutableStateOf(false) }

    // If the app was left open past midnight, jump to the new "today".
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.refreshToday() }

    val isToday = day.date == today
    val total = day.daily.size + day.tasks.size
    val done = day.daily.count { it.done } + day.tasks.count { it.isDone }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(dayTitle(day.date, today))
                        Text(
                            text = day.date.format(dateFormat) +
                                if (total > 0) "  •  $done/$total done" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (!isToday) TextButton(onClick = vm::goToToday) { Text("Today") }
                    IconButton(onClick = { vm.shift(-1) }) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous day")
                    }
                    IconButton(onClick = { vm.shift(1) }) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Next day")
                    }
                    IconButton(onClick = { picking = true }) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick date")
                    }
                    IconButton(onClick = vm::clearCompleted, enabled = day.tasks.any { it.isDone }) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear completed")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AddTaskField(onAdd = vm::add)

            if (total == 0) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Nothing planned for this day.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (day.daily.isNotEmpty()) {
                        item(key = "h-daily") { SectionHeader("Every day") }
                        items(day.daily, key = { "d${it.task.id}" }) { item ->
                            TaskRow(
                                title = item.task.title,
                                done = item.done,
                                daily = true,
                                onToggle = { vm.toggle(item) },
                                onEdit = { editing = EditTarget(item.task.title) { vm.rename(item, it) } },
                                onDelete = { vm.delete(item) },
                            )
                            HorizontalDivider()
                        }
                    }
                    if (day.tasks.isNotEmpty()) {
                        item(key = "h-day") { SectionHeader("Just for this day") }
                        items(day.tasks, key = { "t${it.id}" }) { task ->
                            TaskRow(
                                title = task.title,
                                done = task.isDone,
                                daily = false,
                                onToggle = { vm.toggle(task) },
                                onEdit = { editing = EditTarget(task.title) { vm.rename(task, it) } },
                                onDelete = { vm.delete(task) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis =
                day.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        vm.goTo(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }

    editing?.let { target ->
        EditDialog(
            initial = target.initial,
            onDismiss = { editing = null },
            onSave = {
                target.onSave(it)
                editing = null
            },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTaskField(onAdd: (title: String, daily: Boolean) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var daily by rememberSaveable { mutableStateOf(false) }
    val submit = {
        onAdd(text, daily)
        text = ""
        // Always fall back to the one-off mode, so the next to-do can never
        // become a repeating one by accident.
        daily = false
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !daily,
                onClick = { daily = false },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                label = { Text("Just this day") },
            )
            SegmentedButton(
                selected = daily,
                onClick = { daily = true },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                label = { Text("Every day") },
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            label = {
                Text(if (daily) "New to-do, repeats every day" else "New to-do, just this day")
            },
            placeholder = { Text("What needs doing?") },
            leadingIcon = if (daily) {
                { Icon(Icons.Filled.Repeat, contentDescription = null) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = submit, enabled = text.isNotBlank()) {
                    Icon(Icons.Filled.Add, contentDescription = "Add")
                }
            },
        )
    }
}

@Composable
private fun TaskRow(
    title: String,
    done: Boolean,
    daily: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = done, onCheckedChange = { onToggle() })
        Text(
            text = title,
            modifier = Modifier.weight(1f).clickable(onClick = onEdit).padding(vertical = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (done) TextDecoration.LineThrough else null,
            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
        )
        if (daily) {
            Icon(
                Icons.Filled.Repeat,
                contentDescription = "Repeats daily",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Close, contentDescription = "Delete")
        }
    }
}

@Composable
private fun EditDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit to-do") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
