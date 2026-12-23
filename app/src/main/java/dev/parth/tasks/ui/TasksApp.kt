package dev.parth.tasks.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.parth.tasks.TaskFilter
import dev.parth.tasks.TaskSort
import dev.parth.tasks.TasksViewModel
import dev.parth.tasks.UiState
import dev.parth.tasks.data.MarkdownFile
import dev.parth.tasks.data.Dependencies
import dev.parth.tasks.data.NotesRepository
import dev.parth.tasks.data.SavedFilter
import dev.parth.tasks.data.compute as computeStats
import dev.parth.tasks.export.IcsExporter
import dev.parth.tasks.data.Task
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

/** "Today", "Tomorrow", "3d late", a weekday for the next week, else "MMM d". */
private fun relativeDateLabel(date: LocalDate, today: LocalDate): String = when {
    date == today -> "Today"
    date == today.plusDays(1) -> "Tomorrow"
    date == today.minusDays(1) -> "Yesterday"
    date.isBefore(today) -> "${ChronoUnit.DAYS.between(date, today)}d late"
    date.isBefore(today.plusDays(7)) ->
        date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    else -> date.format(SHORT_DATE)
}

@Composable
fun TasksApp(vm: TasksViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var detailTask by remember { mutableStateOf<Task?>(null) }
    var addSheetPrefill by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.message, state.undo) {
        val undo = state.undo
        val message = state.message
        when {
            undo != null -> {
                val result = snackbarHostState.showSnackbar(
                    message = undo.label,
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) vm.undo() else vm.clearUndo()
            }

            message != null -> {
                // The snackbar is transient; the persistent error banner in MainScreen
                // stays until the user dismisses it, so a failed save is never silent.
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.chooseVault(uri)
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refresh()
    }
    val icsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) vm.exportIcs(uri)
    }
    val chooseVault: () -> Unit = { treeLauncher.launch(state.vaultUri) }
    val grantAccess: () -> Unit = {
        val intent = allFilesAccessIntent(context)
        if (context.packageManager.resolveActivity(intent, 0) != null) settingsLauncher.launch(intent)
    }

    if (state.notesSection != null) {
        NotesScreen(
            section = state.notesSection!!,
            notes = state.notes,
            onAdd = vm::addNote,
            onDelete = vm::deleteNote,
            onBack = vm::closeNotes
        )
    } else if (state.backups != null) {
        BackupsScreen(
            backups = state.backups!!,
            previewContent = state.backupPreview,
            onBack = vm::closeBackups,
            onPreview = vm::previewBackup,
            onDismissPreview = vm::dismissBackupPreview,
            onRestore = vm::restoreBackup
        )
    } else if (state.statsOpen) {
        StatsScreen(
            stats = remember(state.tasks) { computeStats(state.tasks, LocalDate.now()) },
            onBack = vm::closeStats
        )
    } else if (showSettings) {
        SettingsScreen(
            state = state,
            onBack = { showSettings = false },
            onChooseVault = chooseVault,
            onChooseFile = vm::openFilePicker,
            onRescan = vm::rescanVault,
            onDefaultTagChange = vm::setDefaultTag,
            onDefaultTomorrowChange = vm::setDefaultTomorrow,
            onBriefingEnabledChange = vm::setBriefingEnabled,
            onArchiveCompleted = vm::archiveCompleted,
            onAiEndpointChange = vm::setAiEndpoint,
            onAiTokenChange = vm::setAiToken,
            onTestAi = vm::testAiConnection,
            onOpenBackups = vm::openBackups,
            onExportIcs = { icsLauncher.launch(IcsExporter.suggestedFileName()) }
        )
    } else {
        MainScreen(
            state = state,
            snackbarHostState = snackbarHostState,
            onRefresh = vm::refresh,
            onFilter = vm::setFilter,
            onSearch = vm::setSearch,
            onProject = vm::setProject,
            onToggle = vm::requestToggle,
            onOpenTask = { detailTask = it },
            onAdd = { text, date, time ->
                vm.createTask(title = text, due = date, reminder = time)
            },
            onSettings = { showSettings = true; vm.loadArchiveCount() },
            onGrantAccess = grantAccess,
            onChooseVault = chooseVault,
            onChooseFile = vm::openFilePicker,
            onRescan = vm::rescanVault,
            onDismissMessage = vm::clearMessage,
            onWorkTag = vm::setWorkTag,
            onOpenNotes = vm::openNotes,
            onReschedule = vm::rescheduleTask,
            onOpenAddSheet = { addSheetPrefill = it },
            onBrainDump = vm::openBrainDump,
            onWeeklyReview = vm::openWeeklyReview,
            onApplySavedFilter = vm::applySavedFilter,
            onSaveCurrentFilter = vm::saveCurrentFilter,
            onDeleteSavedFilter = vm::deleteSavedFilter,
            onCompleteTasks = vm::completeTasks,
            onDeleteTasks = vm::deleteTasks,
            onStartWork = vm::startWork,
            onAutoTomorrowChange = vm::setDefaultTomorrow,
            onSort = vm::setSort,
            onDismissBriefing = vm::dismissBriefing,
            onArchiveCompleted = vm::archiveCompleted,
            onBriefingEnabledChange = vm::setBriefingEnabled,
            onOpenStats = vm::openStats
        )
    }

    state.mdFiles?.let { files ->
        FilePickerDialog(files = files, onDismiss = vm::closeFilePicker, onPick = vm::chooseTaskFile)
    }

    if (state.brainDumpOpen) {
        BrainDumpDialog(
            input = state.brainDumpInput,
            busy = state.aiBusy,
            results = state.brainDumpResults,
            onInputChange = vm::setBrainDumpInput,
            onConvert = vm::convertBrainDump,
            onAdd = vm::addBrainDumpTasks,
            onDismiss = vm::closeBrainDump
        )
    }

    if (state.weeklyReviewOpen) {
        WeeklyReviewDialog(
            review = state.weeklyReviewText,
            busy = state.aiBusy,
            onRun = vm::runWeeklyReview,
            onDismiss = vm::closeWeeklyReview
        )
    }

    state.confirmComplete?.let { task ->
        AlertDialog(
            onDismissRequest = vm::dismissCompleteConfirm,
            title = { Text("Task is blocked") },
            text = {
                Text(
                    (Dependencies.describe(task, state.tasks) ?: "Another open task depends on this one.")
                        + "\n\nComplete anyway?"
                )
            },
            confirmButton = {
                TextButton(onClick = vm::confirmCompleteTask) { Text("Complete anyway") }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissCompleteConfirm) { Text("Cancel") }
            }
        )
    }

    addSheetPrefill?.let { prefill ->        AddTaskSheet(
            initialTitle = prefill,
            defaultTag = state.defaultTag,
            knownTags = state.allTags,
            defaultScheduled = if (state.defaultTomorrow) LocalDate.now().plusDays(1) else null,
            onDismiss = { addSheetPrefill = null },
            onAdd = { input ->
                vm.createTask(
                    title = input.title,
                    due = input.due,
                    scheduled = input.scheduled,
                    start = input.start,
                    priority = input.priority,
                    recurrence = input.recurrence,
                    startWork = input.startWork
                )
                addSheetPrefill = null
            }
        )
    }

    detailTask?.let { task ->
        TaskDetailSheet(
            task = task,
            onDismiss = { detailTask = null },
            onSave = { title, due, scheduled, start, priority, reminder ->
                vm.saveTask(task, title, due, scheduled, start, priority, reminder)
                detailTask = null
            },
            onDelete = {
                vm.deleteTask(task)
                detailTask = null
            },
            aiBusy = state.aiBusy,
            aiResult = state.aiResult,
            aiStatus = state.aiStatus,
            aiSteps = state.aiSteps,
            dependencyText = Dependencies.describe(task, state.tasks),
            onAiAction = { action -> vm.runAiAction(task, action) },
            onApplyAi = {
                vm.applyAiResult(task)
                detailTask = null
            },
            onDiscardAi = vm::discardAiResult,
            onBreakIntoSubtasks = { vm.breakIntoSubtasks(task) },
            onAddSubtask = { step -> vm.addSubtask(task, step) },
            onAddAllSubtasks = {
                state.aiSteps?.forEach { step -> vm.addSubtask(task, step) }
                vm.discardAiSteps()
            },
            onDiscardSteps = vm::discardAiSteps
        )
    }
}

private fun allFilesAccessIntent(context: Context): Intent =
    Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(
    state: UiState,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onFilter: (TaskFilter) -> Unit,
    onSearch: (String) -> Unit,
    onProject: (String?) -> Unit,
    onToggle: (Task) -> Unit,
    onOpenTask: (Task) -> Unit,
    onAdd: (String, LocalDate?, LocalTime?) -> Unit,
    onSettings: () -> Unit,
    onGrantAccess: () -> Unit,
    onChooseVault: () -> Unit,
    onChooseFile: () -> Unit,
    onRescan: () -> Unit,
    onDismissMessage: () -> Unit,
    onWorkTag: (Task, String?) -> Unit,
    onOpenNotes: (NotesRepository.Section) -> Unit,
    onReschedule: (Task, LocalDate) -> Unit,
    onOpenAddSheet: (String) -> Unit,
    onApplySavedFilter: (SavedFilter) -> Unit,
    onSaveCurrentFilter: (String) -> Unit,
    onDeleteSavedFilter: (SavedFilter) -> Unit,
    onBrainDump: () -> Unit,
    onWeeklyReview: () -> Unit,
    onCompleteTasks: (List<Task>) -> Unit,
    onDeleteTasks: (List<Task>) -> Unit,
    onStartWork: (Task) -> Unit,
    onAutoTomorrowChange: (Boolean) -> Unit,
    onSort: (TaskSort) -> Unit,
    onDismissBriefing: () -> Unit,
    onArchiveCompleted: () -> Unit,
    onBriefingEnabledChange: (Boolean) -> Unit,
    onOpenStats: () -> Unit
) {
    var calendarMode by rememberSaveable { mutableStateOf(false) }
    var boardMode by rememberSaveable { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<Int>?>(null) }
    var pendingDelete by remember { mutableStateOf<Set<Int>?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Tasks", fontWeight = FontWeight.SemiBold)
                        state.sourceName?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (state.hasSource) {
                        IconButton(onClick = {
                            calendarMode = !calendarMode
                            if (calendarMode) boardMode = false
                        }) {
                            Icon(
                                if (calendarMode) Icons.AutoMirrored.Filled.List else Icons.Default.DateRange,
                                contentDescription = if (calendarMode) "List view" else "Calendar view"
                            )
                        }
                        IconButton(onClick = {
                            boardMode = !boardMode
                            if (boardMode) calendarMode = false
                        }) {
                            Icon(
                                if (boardMode) Icons.AutoMirrored.Filled.List else Icons.Default.Menu,
                                contentDescription = if (boardMode) "List view" else "Board view"
                            )
                        }
                        IconButton(onClick = {
                            selection = if (selection == null) emptySet() else null
                        }) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = if (selection == null) "Select tasks" else "Exit selection"
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                    IconButton(onClick = { moreMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Ideas") },
                            onClick = { moreMenu = false; onOpenNotes(NotesRepository.Section.IDEAS) }
                        )
                        DropdownMenuItem(
                            text = { Text("Research") },
                            onClick = { moreMenu = false; onOpenNotes(NotesRepository.Section.RESEARCH) }
                        )
                        DropdownMenuItem(
                            text = { Text("Brain dump") },
                            onClick = { moreMenu = false; onBrainDump() }
                        )
                        DropdownMenuItem(
                            text = { Text("Weekly review") },
                            onClick = { moreMenu = false; onWeeklyReview() }
                        )
                        DropdownMenuItem(
                            text = { Text("Statistics") },
                            onClick = { moreMenu = false; onOpenStats() }
                        )
                        HorizontalDivider()
                        TaskSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("Sort: ${option.label}") },
                                leadingIcon = {
                                    if (state.sort == option) {
                                        Icon(Icons.Default.Check, contentDescription = null)
                                    }
                                },
                                onClick = { moreMenu = false; onSort(option) }
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (state.hasSource) QuickAddBar(
                onAdd = onAdd,
                onOpenEditor = onOpenAddSheet,
                knownTags = state.allTags,
                autoTomorrow = state.defaultTomorrow,
                onAutoTomorrowChange = onAutoTomorrowChange
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            FilterRow(selected = state.filter, onSelect = onFilter, countFor = state::countFor)
            state.message?.let { message ->
                ErrorBanner(message = message, onDismiss = onDismissMessage)
            }
            if (state.hasSource) {
                SavedFiltersRow(
                    filters = state.savedFilters,
                    activeName = state.activeSavedName,
                    onApply = onApplySavedFilter,
                    onDelete = onDeleteSavedFilter,
                    onSaveCurrent = onSaveCurrentFilter
                )
                if (state.projectRoots.isNotEmpty()) ProjectRow(state.projectRoots, state.project, onProject)
                SearchField(state.search, onSearch)
            }
            state.briefingText?.let { text ->
                BriefingCard(text = text, onDismiss = onDismissBriefing)
            }
            selection?.let { sel ->
                SelectionActionBar(
                    count = sel.size,
                    onClose = { selection = null },
                    onComplete = {
                        onCompleteTasks(state.tasks.filter { it.lineIndex in sel })
                        selection = null
                    },
                    onDelete = { pendingDelete = sel }
                )
            }
            when {
                state.hasSource && boardMode -> KanbanBoard(
                    state = state,
                    onToggle = onToggle,
                    onOpenTask = onOpenTask,
                    onWorkTag = onWorkTag
                )

                state.hasSource && calendarMode -> TaskCalendar(
                    state = state,
                    onToggle = onToggle,
                    onOpenTask = onOpenTask,
                    onReschedule = onReschedule
                )

                state.hasSource && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.hasSource && state.visibleTasks.isEmpty() -> EmptyState(state.filter, tips = state.tasks.isEmpty())

                state.hasSource -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    val groups = if (state.sort == TaskSort.PROJECT) {
                        state.groupedTasks
                    } else {
                        listOf(null to state.visibleTasks)
                    }
                    groups.forEach { (header, groupTasks) ->
                        if (header != null) {
                            item(key = "header-$header") {
                                Text(
                                    header,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        items(groupTasks, key = { it.lineIndex }) { task ->
                            val selected = selection?.contains(task.lineIndex) == true
                            SwipeableRow(
                                onComplete = { onToggle(task) },
                                onDelete = { pendingDelete = setOf(task.lineIndex) }
                            ) { rowModifier ->
                                TaskRow(
                                    task = task,
                                    onToggle = {
                                        if (selection != null) {
                                            selection = toggleSelection(selection!!, task.lineIndex)
                                        } else {
                                            onToggle(task)
                                        }
                                    },
                                    onClick = {
                                        if (selection != null) {
                                            selection = toggleSelection(selection!!, task.lineIndex)
                                        } else {
                                            onOpenTask(task)
                                        }
                                    },
                                    onWorkTag = { tag -> onWorkTag(task, tag) },
                                    onStartWork = { onStartWork(task) },
                                    modifier = rowModifier,
                                    blockedText = Dependencies.describe(task, state.tasks)
                                )
                            }
                            if (selected) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.primary,
                                    thickness = 2.dp
                                )
                            } else {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }

                state.needsAllFilesAccess -> GrantAccessCard(onGrantAccess)

                else -> SetupCard(
                    title = "No task file found",
                    body = "No Obsidian vault with tasks was detected automatically. Scan again, or pick your vault folder manually.",
                    onRescan = onRescan,
                    onChooseVault = onChooseVault
                )
            }
        }
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${toDelete.size} task(s)?") },
            text = { Text("They are removed from your task file. A backup is kept and Undo is offered.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTasks(state.tasks.filter { it.lineIndex in toDelete })
                        pendingDelete = null
                        selection = null
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss error")
            }
        }
    }
}

@Composable
private fun BriefingCard(text: String, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp, end = 4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Daily briefing", style = MaterialTheme.typography.labelMedium)
                MarkdownText(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss briefing")
            }
        }
    }
}

@Composable
private fun FilterRow(selected: TaskFilter, onSelect: (TaskFilter) -> Unit, countFor: (TaskFilter) -> Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TaskFilter.entries.forEach { filter ->
            val count = countFor(filter)
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(if (count > 0) "${filter.label} $count" else filter.label) }
            )
        }
    }
}

@Composable
private fun ProjectRow(tags: List<Pair<String, Int>>, selected: String?, onSelect: (String?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tags.forEach { (tag, count) ->
            FilterChip(
                selected = tag == selected,
                onClick = { onSelect(tag) },
                label = { Text(if (count > 1) "$tag $count" else tag) }
            )
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text("Search tasks") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        textStyle = MaterialTheme.typography.bodyMedium
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TaskRow(
    task: Task,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onWorkTag: ((String?) -> Unit)? = null,
    onStartWork: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    blockedText: String? = null
) {
    val today = LocalDate.now()
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (onWorkTag != null) menu = true }
            )
            .padding(
                start = (8 + (task.indent / 2).coerceAtMost(4) * 12).dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 4.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = task.isCompleted,
            onCheckedChange = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle()
            },
            modifier = Modifier.semantics {
                contentDescription = if (task.isCompleted) {
                    "Mark ${task.title} as not done"
                } else {
                    "Complete ${task.title}"
                }
            }
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            if (task.due != null || task.scheduled != null || task.start != null || task.priority.emoji != null || task.recurrence != null || task.tags.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    task.due?.let { date ->
                        MetaChip(
                            label = "📅 ${relativeDateLabel(date, today)}",
                            color = if (!task.isCompleted && date.isBefore(today)) MaterialTheme.colorScheme.errorContainer else null
                        )
                    }
                    task.scheduled?.let { date ->
                        MetaChip(
                            label = "⏳ ${relativeDateLabel(date, today)}",
                            color = if (!task.isCompleted && date.isBefore(today)) MaterialTheme.colorScheme.errorContainer else null
                        )
                    }
                    task.start?.let { MetaChip("🛫 ${it.format(SHORT_DATE)}") }
                    task.priority.emoji?.let { MetaChip(it) }
                    task.recurrence?.let { MetaChip("🔁 $it") }
                    task.tags.take(3).forEach { MetaChip(it, color = MaterialTheme.colorScheme.secondaryContainer) }
                    blockedText?.let { MetaChip("⛔ Blocked", color = MaterialTheme.colorScheme.errorContainer) }
                }
            }
        }
        if (menu) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Start work") }, onClick = {
                    menu = false
                    if (onStartWork != null) onStartWork() else onWorkTag?.invoke("#working")
                })
                DropdownMenuItem(text = { Text("Needs review") }, onClick = { menu = false; onWorkTag?.invoke("#review") })
                DropdownMenuItem(text = { Text("Clear work tag") }, onClick = { menu = false; onWorkTag?.invoke(null) })
            }
        }
    }
}

@Composable
private fun MetaChip(label: String, color: Color? = null) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color ?: MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QuickAddBar(
    onAdd: (String, LocalDate?, LocalTime?) -> Unit,
    onOpenEditor: (String) -> Unit,
    knownTags: List<String>,
    autoTomorrow: Boolean,
    onAutoTomorrowChange: (Boolean) -> Unit
) {
    var text by rememberSaveable { mutableStateOf("") }
    var startWork by rememberSaveable { mutableStateOf(false) }
    var shortcutDate by remember { mutableStateOf<LocalDate?>(null) }
    var shortcutTime by remember { mutableStateOf<LocalTime?>(null) }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(if (startWork) "${text.trim()} #working" else text, shortcutDate, shortcutTime)
            text = ""
            shortcutDate = null
            shortcutTime = null
        }
    }
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            val tagQuery = InputSuggestions.trailingTag(text)
            val tagMatches = tagQuery?.let { InputSuggestions.matchingTags(knownTags, it) } ?: emptyList()
            val shortcut = InputSuggestions.findDateShortcut(text)
            val chipDate = shortcutDate
            val timeShortcut = InputSuggestions.findTimeShortcut(text)
            val chipTime = shortcutTime
            if (tagMatches.isNotEmpty() || shortcut != null || chipDate != null || timeShortcut != null || chipTime != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tagMatches.forEach { tag ->
                        SuggestionChip(
                            onClick = { text = InputSuggestions.applyTag(text, tag) },
                            label = { Text(tag) }
                        )
                    }
                    if (shortcut != null) {
                        SuggestionChip(
                            onClick = {
                                text = shortcut.remaining
                                shortcutDate = shortcut.date
                            },
                            label = { Text("${shortcut.token} → ${InputSuggestions.formatDate(shortcut.date)}") }
                        )
                    }
                    if (chipDate != null) {
                        SuggestionChip(
                            onClick = { shortcutDate = null },
                            label = { Text("📅 ${InputSuggestions.formatDate(chipDate)} ✕") }
                        )
                    }
                    if (timeShortcut != null) {
                        SuggestionChip(
                            onClick = {
                                text = timeShortcut.remaining
                                shortcutTime = timeShortcut.time
                            },
                            label = { Text("${timeShortcut.token} → ${timeShortcut.time}") }
                        )
                    }
                    if (chipTime != null) {
                        SuggestionChip(
                            onClick = { shortcutTime = null },
                            label = { Text("⏰ $chipTime ✕") }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = startWork,
                    onClick = { startWork = !startWork },
                    label = { Text("Work") }
                )
                FilterChip(
                    selected = autoTomorrow,
                    onClick = { onAutoTomorrowChange(!autoTomorrow) },
                    label = { Text("⏳ Tomorrow") }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Add a task · tom · #tag") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        IconButton(onClick = { onOpenEditor(text) }) {
                            Icon(Icons.Default.Create, contentDescription = "Open full editor")
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(onClick = submit, enabled = text.isNotBlank()) {
                    Icon(Icons.Default.Add, contentDescription = "Add task")
                }
            }
        }
    }
}

@Composable
private fun GrantAccessCard(onGrantAccess: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Allow file access", style = MaterialTheme.typography.titleLarge)
        Text(
            "Tasks needs \"All files access\" to find your Obsidian vault and read its settings on its own. Nothing leaves your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Button(onClick = onGrantAccess) { Text("Open settings") }
    }
}

@Composable
private fun SetupCard(title: String, body: String, onRescan: () -> Unit, onChooseVault: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRescan) { Text("Scan again") }
            OutlinedButton(onClick = onChooseVault) { Text("Choose folder") }
        }
    }
}

@Composable
private fun EmptyState(filter: TaskFilter, tips: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Nothing here", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            when (filter) {
                TaskFilter.ALL -> "No open tasks in this file."
                TaskFilter.INBOX -> "Inbox is empty. Everything has a date."
                TaskFilter.TODAY -> "Nothing due or scheduled today."
                TaskFilter.UPCOMING -> "Nothing scheduled ahead."
                TaskFilter.OVERDUE -> "Nothing overdue. Nice."
                TaskFilter.WORKING -> "Nothing in progress. Long-press a task and pick Start work."
                TaskFilter.REVIEW -> "Nothing waiting for review."
                TaskFilter.DONE -> "Nothing completed yet."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (tips) {
            Spacer(Modifier.height(24.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Quick add tips", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        "tom → due tomorrow, mon → due Monday",
                        "Type #tag to get tag suggestions",
                        "#working sends it to the Working filter",
                        "The pencil icon opens the full task sheet"
                    ).forEach {
                        Text(
                            "• $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    state: UiState,
    onBack: () -> Unit,
    onChooseVault: () -> Unit,
    onChooseFile: () -> Unit,
    onRescan: () -> Unit,
    onDefaultTagChange: (String) -> Unit,
    onDefaultTomorrowChange: (Boolean) -> Unit,
    onBriefingEnabledChange: (Boolean) -> Unit,
    onArchiveCompleted: () -> Unit,
    onAiEndpointChange: (String) -> Unit,
    onAiTokenChange: (String) -> Unit,
    onTestAi: () -> Unit,
    onOpenBackups: () -> Unit,
    onExportIcs: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsRow(
                label = "Task file",
                value = state.sourceName ?: "Not set",
                detail = state.sourceDetail,
                action = if (state.allFilesAccessGranted) "Rescan vault" else null,
                onClick = onRescan
            )
            SettingsRow(
                label = "Vault folder (manual)",
                value = state.vaultName ?: "Not set",
                detail = null,
                action = "Choose folder",
                onClick = onChooseVault
            )
            SettingsRow(
                label = "Task file (manual)",
                value = "Pick a markdown file inside the vault",
                detail = null,
                action = "Choose file",
                onClick = onChooseFile
            )
            OutlinedTextField(
                value = state.defaultTag,
                onValueChange = onDefaultTagChange,
                label = { Text("Default tag for new tasks") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Default new tasks to tomorrow", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Adds a ⏳ scheduled date for tomorrow to tasks you create",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.defaultTomorrow, onCheckedChange = onDefaultTomorrowChange)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Daily briefing", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Short AI summary of today's list, once a day (needs the AI endpoint)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.briefingEnabled, onCheckedChange = onBriefingEnabledChange)
            }

            HorizontalDivider()
            Text("AI", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.aiEndpoint,
                onValueChange = onAiEndpointChange,
                label = { Text("AI endpoint") },
                placeholder = { Text("https://your-worker.workers.dev") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.aiToken,
                onValueChange = onAiTokenChange,
                label = { Text("AI token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onTestAi, enabled = !state.aiBusy) { Text("Test connection") }
                state.aiStatus?.let {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                "AI actions run through your Pi agent worker and appear in the task sheet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Backups of the task file are kept in the app's private storage, last 10 versions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SettingsRow(
                label = "Backups",
                value = "Browse and restore saved versions",
                detail = null,
                action = "Open backups",
                onClick = onOpenBackups
            )
            SettingsRow(
                label = "Archive completed",
                value = "${state.archivedCount} task(s) in the archive file",
                detail = "Moves done and cancelled tasks to \"<task file> Archive.md\"",
                action = "Archive",
                onClick = onArchiveCompleted
            )
            SettingsRow(
                label = "Calendar export",
                value = "Save open tasks as an .ics file",
                detail = null,
                action = "Export .ics",
                onClick = onExportIcs
            )
        }
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
    detail: String?,
    action: String?,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (action != null) {
                TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(action) }
            }
        }
    }
}

@Composable
private fun FilePickerDialog(files: List<MarkdownFile>, onDismiss: () -> Unit, onPick: (MarkdownFile) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = files.filter { it.relativePath.contains(query, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose task file") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter files") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filtered, key = { it.uri.toString() }) { file ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(file) }
                                .padding(horizontal = 4.dp, vertical = 10.dp)
                        ) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge)
                            if (file.relativePath != file.name) {
                                Text(
                                    file.relativePath.substringBeforeLast("/"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No markdown files match.",
                                modifier = Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
