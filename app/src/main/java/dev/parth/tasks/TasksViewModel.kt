package dev.parth.tasks

import android.app.Application
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.parth.tasks.data.DateKind
import dev.parth.tasks.data.Backup
import dev.parth.tasks.data.AiClient
import dev.parth.tasks.data.LineEdit
import dev.parth.tasks.data.list as listBackups
import dev.parth.tasks.data.read as readBackup
import dev.parth.tasks.data.restore as restoreBackup
import dev.parth.tasks.export.IcsExporter
import dev.parth.tasks.data.MarkdownFile
import dev.parth.tasks.data.NotesRepository
import dev.parth.tasks.data.Priority
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TaskSource
import dev.parth.tasks.data.TaskStatus
import dev.parth.tasks.data.TasksEditor
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultDiscovery
import dev.parth.tasks.data.VaultRepository
import dev.parth.tasks.reminders.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class TaskFilter(val label: String) {
    ALL("All"),
    INBOX("Inbox"),
    TODAY("Today"),
    UPCOMING("Upcoming"),
    OVERDUE("Overdue"),
    WORKING("Working"),
    REVIEW("Review"),
    DONE("Done")
}

data class UndoState(val label: String, val content: String)

/** One-shot AI helpers offered in the task sheet. */
enum class AiAction(val label: String, val instruction: String) {
    FIX_GRAMMAR("Fix grammar", "fix grammar, spelling and punctuation, keeping the meaning"),
    REWRITE("Rewrite", "rewrite it to be clear, concise and actionable"),
    SHORTEN("Shorten", "make it shorter without losing meaning"),
    SUGGEST("Next step", "suggest the single next concrete step for it")
}

data class UiState(
    val loading: Boolean = true,
    val tasks: List<Task> = emptyList(),
    val filter: TaskFilter = TaskFilter.ALL,
    val search: String = "",
    val project: String? = null,
    val sourceName: String? = null,
    val sourceDetail: String? = null,
    val hasSource: Boolean = false,
    val needsAllFilesAccess: Boolean = false,
    val allFilesAccessGranted: Boolean = false,
    val defaultTag: String = "#todo",
    val defaultTomorrow: Boolean = false,
    val aiEndpoint: String = "",
    val aiToken: String = "",
    val aiBusy: Boolean = false,
    val aiResult: String? = null,
    val aiStatus: String? = null,
    val message: String? = null,
    val mdFiles: List<MarkdownFile>? = null,
    val vaultUri: Uri? = null,
    val vaultName: String? = null,
    val notesSection: NotesRepository.Section? = null,
    val notes: List<NotesRepository.Note> = emptyList(),
    val notesLoading: Boolean = false,
    val undo: UndoState? = null,
    val backups: List<Backup>? = null,
    val backupPreview: String? = null
) {
    val visibleTasks: List<Task>
        get() {
            val today = LocalDate.now()
            val query = search.trim()
            return tasks.asSequence()
                .filter { task ->
                    when (filter) {
                        TaskFilter.ALL -> !task.isCompleted
                        TaskFilter.INBOX -> !task.isCompleted && task.relevantDate == null
                        TaskFilter.TODAY -> !task.isCompleted && task.relevantDate == today
                        TaskFilter.UPCOMING -> !task.isCompleted && (task.relevantDate?.isAfter(today) == true)
                        TaskFilter.OVERDUE -> !task.isCompleted && (task.relevantDate?.isBefore(today) == true)
                        TaskFilter.WORKING -> !task.isCompleted && task.tags.contains("#working")
                        TaskFilter.REVIEW -> !task.isCompleted && task.tags.contains("#review")
                        TaskFilter.DONE -> task.isCompleted
                    }
                }
                .filter { task -> project == null || task.tags.contains(project) }
                .filter { task ->
                    query.isEmpty() ||
                        task.title.contains(query, ignoreCase = true) ||
                        task.tags.any { it.contains(query, ignoreCase = true) }
                }
                .sortedWith(
                    compareBy<Task>(
                        { it.relevantDate ?: LocalDate.MAX },
                        { it.priority.sortOrder },
                        { it.lineIndex }
                    )
                )
                .toList()
        }

    /** Project tags from open tasks, most used first. */
    val projectTags: List<String>
        get() = tasks.asSequence()
            .filter { !it.isCompleted }
            .flatMap { it.tags.asSequence() }
            .filter { it != "#todo" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(12)
            .toList()

    /** Every tag used in the file, for autocomplete. */
    val allTags: List<String>
        get() = tasks.asSequence()
            .flatMap { it.tags.asSequence() }
            .distinct()
            .sorted()
            .toList()

    fun tasksOn(date: LocalDate): List<Task> =
        tasks.filter { !it.isCompleted && it.dates.contains(date) }
            .sortedWith(compareBy({ it.priority.sortOrder }, { it.lineIndex }))

    /** Number of tasks that would show under [filter] with the current search/project. */
    fun countFor(filter: TaskFilter): Int {
        val today = LocalDate.now()
        val query = search.trim()
        return tasks.count { task ->
            val matchesFilter = when (filter) {
                TaskFilter.ALL -> !task.isCompleted
                TaskFilter.INBOX -> !task.isCompleted && task.relevantDate == null
                TaskFilter.TODAY -> !task.isCompleted && task.relevantDate == today
                TaskFilter.UPCOMING -> !task.isCompleted && (task.relevantDate?.isAfter(today) == true)
                TaskFilter.OVERDUE -> !task.isCompleted && (task.relevantDate?.isBefore(today) == true)
                TaskFilter.WORKING -> !task.isCompleted && task.tags.contains("#working")
                TaskFilter.REVIEW -> !task.isCompleted && task.tags.contains("#review")
                TaskFilter.DONE -> task.isCompleted
            }
            matchesFilter &&
                (project == null || task.tags.contains(project)) &&
                (query.isEmpty() || task.title.contains(query, true) || task.tags.any { it.contains(query, true) })
        }
    }
}

class TasksViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = VaultRepository(app)
    private val notesRepo = NotesRepository(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var autoDetectTried = false

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val hasAccess = VaultDiscovery.hasAllFilesAccess()
            val canRequest = VaultDiscovery.canRequestAllFilesAccess()
            _state.update {
                it.copy(
                    loading = true,
                    needsAllFilesAccess = canRequest && !hasAccess && !it.hasSource,
                    allFilesAccessGranted = hasAccess,
                    vaultUri = repo.vaultUri(),
                    vaultName = repo.vaultName(),
                    defaultTag = repo.defaultTag(),
                    defaultTomorrow = repo.defaultTomorrow(),
                    aiEndpoint = repo.aiEndpoint(),
                    aiToken = repo.aiToken()
                )
            }

            val source = withContext(Dispatchers.IO) {
                var current = repo.source()
                if (current == null && hasAccess && !autoDetectTried) {
                    autoDetectTried = true
                    val found = runCatching { VaultDiscovery.discover() }.getOrNull()
                    if (found != null) {
                        repo.saveDirectSource(found.taskFile)
                        found.globalFilter?.let(repo::saveDefaultTag)
                        current = TaskSource.Direct(found.taskFile)
                    }
                }
                current
            }

            if (source == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        hasSource = false,
                        sourceName = null,
                        sourceDetail = null,
                        tasks = emptyList(),
                        defaultTag = repo.defaultTag()
                    )
                }
                return@launch
            }

            runCatching {
                withContext(Dispatchers.IO) { TasksParser.parseFile(repo.read(source)) }
            }.onSuccess { tasks ->
                _state.update {
                    it.copy(
                        tasks = tasks,
                        loading = false,
                        hasSource = true,
                        sourceName = source.displayName,
                        sourceDetail = source.detail,
                        needsAllFilesAccess = false
                    )
                }
                withContext(Dispatchers.IO) { Reminders.schedule(getApplication()) }
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        loading = false,
                        hasSource = true,
                        sourceName = source.displayName,
                        sourceDetail = source.detail,
                        message = e.message ?: "Failed to read task file"
                    )
                }
            }
        }
    }

    fun rescanVault() {
        autoDetectTried = false
        refresh()
    }

    fun setFilter(filter: TaskFilter) = _state.update { it.copy(filter = filter) }
    fun setSearch(text: String) = _state.update { it.copy(search = text) }
    fun setProject(tag: String?) = _state.update { it.copy(project = if (it.project == tag) null else tag) }

    fun toggleDone(task: Task) {
        val today = LocalDate.now()
        val edit = LineEdit(task.raw, task.lineIndex) { line -> TasksEditor.toggleDone(line, today) }
        val next = if (task.status == TaskStatus.TODO) TasksEditor.nextOccurrence(task, today) else null
        apply(listOf(edit), appendLine = next, undoLabel = if (task.isCompleted) "Task reopened" else "Task completed")
    }

    /** Set or clear the work-state tag (#working / #review) on a task. */
    fun setWorkTag(task: Task, tag: String?) {
        apply(listOf(LineEdit(task.raw, task.lineIndex) { line -> TasksEditor.setWorkTag(line, tag) }))
    }

    /** Move a task's primary date (due, else scheduled, else start) to [date]. */
    fun rescheduleTask(task: Task, date: LocalDate) {
        val kind = when {
            task.due != null -> DateKind.DUE
            task.scheduled != null -> DateKind.SCHEDULED
            task.start != null -> DateKind.START
            else -> DateKind.DUE
        }
        apply(listOf(LineEdit(task.raw, task.lineIndex) { line -> TasksEditor.setDate(line, kind, date) }))
    }

    fun saveTask(
        original: Task,
        title: String,
        due: LocalDate?,
        scheduled: LocalDate?,
        start: LocalDate?,
        priority: Priority
    ) {
        val edit = LineEdit(original.raw, original.lineIndex) { line ->
            var out = TasksEditor.setTitle(line, title)
            out = TasksEditor.setDate(out, DateKind.DUE, due)
            out = TasksEditor.setDate(out, DateKind.SCHEDULED, scheduled)
            out = TasksEditor.setDate(out, DateKind.START, start)
            out = TasksEditor.setPriority(out, priority)
            out
        }
        apply(listOf(edit))
    }

    fun deleteTask(task: Task) = apply(listOf(LineEdit(task.raw, task.lineIndex) { null }), undoLabel = "Task deleted")

    fun addTask(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = repo.source() ?: throw IllegalStateException("No task file selected")
                    repo.applyEdits(
                        source,
                        appendLine = null,
                        prependLine = TasksEditor.composeTask(
                            title = title,
                            defaultTag = repo.defaultTag(),
                            scheduled = repo.defaultNewTaskDate()
                        )
                    )
                }
            }.onSuccess {
                refresh()
            }.onFailure { e ->
                _state.update { it.copy(message = e.message ?: "Failed to add task") }
            }
        }
    }

    /** Create a task from the full add-task sheet and insert it at the top. */
    fun createTask(
        title: String,
        due: LocalDate? = null,
        scheduled: LocalDate? = null,
        start: LocalDate? = null,
        priority: Priority = Priority.NORMAL,
        recurrence: String? = null,
        startWork: Boolean = false
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = repo.source() ?: throw IllegalStateException("No task file selected")
                    repo.applyEdits(
                        source,
                        prependLine = TasksEditor.composeTask(
                            title = title,
                            defaultTag = repo.defaultTag(),
                            due = due,
                            scheduled = scheduled ?: repo.defaultNewTaskDate(),
                            start = start,
                            priority = priority,
                            recurrence = recurrence,
                            startWork = startWork
                        )
                    )
                }
            }.onSuccess {
                refresh()
            }.onFailure { e ->
                _state.update { it.copy(message = e.message ?: "Failed to add task") }
            }
        }
    }

    private fun apply(edits: List<LineEdit>, appendLine: String? = null, undoLabel: String? = null) {
        viewModelScope.launch {
            var before: String? = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = repo.source() ?: throw IllegalStateException("No task file selected")
                    if (undoLabel != null) before = repo.read(source)
                    repo.applyEdits(source, edits, appendLine)
                }
            }.onSuccess {
                val label = undoLabel
                val snapshot = before
                if (label != null && snapshot != null) {
                    _state.update { it.copy(undo = UndoState(label, snapshot)) }
                }
                refresh()
            }.onFailure { e ->
                _state.update { it.copy(message = e.message ?: "Failed to save") }
                refresh()
            }
        }
    }

    /** Restores the file content captured before the last undoable action. */
    fun undo() {
        val action = _state.value.undo ?: return
        _state.update { it.copy(undo = null) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    repo.restoreContent(action.content)
                }
            }.onSuccess {
                refresh()
            }.onFailure { e ->
                _state.update { it.copy(message = e.message ?: "Undo failed") }
                refresh()
            }
        }
    }

    fun clearUndo() = _state.update { it.copy(undo = null) }

    fun chooseVault(uri: Uri) {
        val name = DocumentFile.fromTreeUri(getApplication(), uri)?.name
        repo.saveVault(uri, name)
        repo.clearDirectSource()
        _state.update { it.copy(hasSource = false) }
        refresh()
    }

    fun openFilePicker() {
        val vault = repo.vaultUri() ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repo.listMarkdownFiles(vault) } }
                .onSuccess { files -> _state.update { it.copy(mdFiles = files) } }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Failed to list vault") } }
        }
    }

    fun closeFilePicker() = _state.update { it.copy(mdFiles = null) }

    fun chooseTaskFile(file: MarkdownFile) {
        repo.saveSafSource(file.uri, file.relativePath)
        _state.update { it.copy(mdFiles = null) }
        refresh()
    }

    fun setDefaultTag(tag: String) {
        repo.saveDefaultTag(tag)
        _state.update { it.copy(defaultTag = tag) }
    }

    fun setDefaultTomorrow(enabled: Boolean) {
        repo.saveDefaultTomorrow(enabled)
        _state.update { it.copy(defaultTomorrow = enabled) }
    }

    // ---- AI actions --------------------------------------------------------

    fun setAiEndpoint(value: String) {
        repo.saveAiEndpoint(value)
        _state.update { it.copy(aiEndpoint = value, aiStatus = null) }
    }

    fun setAiToken(value: String) {
        repo.saveAiToken(value)
        _state.update { it.copy(aiToken = value, aiStatus = null) }
    }

    fun clearAiStatus() = _state.update { it.copy(aiStatus = null) }

    /** Sends a tiny prompt to the configured endpoint to check it end to end. */
    fun testAiConnection() {
        val endpoint = _state.value.aiEndpoint
        if (endpoint.isBlank()) {
            _state.update { it.copy(aiStatus = "Set an AI endpoint first") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(aiBusy = true, aiStatus = "Testing…") }
            runCatching {
                withContext(Dispatchers.IO) {
                    AiClient(endpoint, _state.value.aiToken)
                        .chat("Reply with the single word: pong")
                }
            }.onSuccess { answer ->
                _state.update { it.copy(aiBusy = false, aiStatus = "Connection OK: ${answer.trim().take(80)}") }
            }.onFailure { e ->
                _state.update { it.copy(aiBusy = false, aiStatus = e.message ?: "AI connection failed") }
            }
        }
    }

    /** Runs one AI helper on [task] and stores the answer for review. */
    fun runAiAction(task: Task, action: AiAction) {
        val endpoint = _state.value.aiEndpoint
        if (endpoint.isBlank()) {
            _state.update { it.copy(aiStatus = "Set an AI endpoint in Settings first") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(aiBusy = true, aiResult = null) }
            val prompt = buildString {
                append("You help manage a todo list. For the todo below, ")
                append(action.instruction)
                append(". Reply with only the resulting text: no quotes, no explanation.\n\nTodo: ")
                append(task.title)
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    AiClient(endpoint, _state.value.aiToken).chat(prompt)
                }
            }.onSuccess { answer ->
                _state.update { it.copy(aiBusy = false, aiResult = answer.trim()) }
            }.onFailure { e ->
                _state.update {
                    it.copy(aiBusy = false, aiStatus = e.message, message = e.message ?: "AI request failed")
                }
            }
        }
    }

    /** Applies the reviewed AI answer as the task's new title. */
    fun applyAiResult(task: Task) {
        val result = _state.value.aiResult ?: return
        apply(
            listOf(LineEdit(task.raw, task.lineIndex) { line -> TasksEditor.setTitle(line, result) }),
            undoLabel = "AI edit applied"
        )
        _state.update { it.copy(aiResult = null) }
    }

    fun discardAiResult() = _state.update { it.copy(aiResult = null) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    // ---- notes (Ideas / Research) ------------------------------------------

    fun openNotes(section: NotesRepository.Section) {
        _state.update { it.copy(notesSection = section, notesLoading = true) }
        loadNotes(section)
    }

    fun closeNotes() = _state.update { it.copy(notesSection = null, notes = emptyList()) }

    fun addNote(text: String) {
        val section = _state.value.notesSection ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { notesRepo.add(section, text) } }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Failed to add note") } }
            loadNotes(section)
        }
    }

    fun deleteNote(note: NotesRepository.Note) {
        val section = _state.value.notesSection ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { notesRepo.delete(section, note) } }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Failed to delete note") } }
            loadNotes(section)
        }
    }

    private fun loadNotes(section: NotesRepository.Section) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { notesRepo.load(section) } }
                .onSuccess { notes ->
                    _state.update { if (it.notesSection == section) it.copy(notes = notes, notesLoading = false) else it }
                }
                .onFailure { e ->
                    _state.update { it.copy(notesLoading = false, message = e.message ?: "Failed to load notes") }
                }
        }
    }

    // ---- backups / export -------------------------------------------------

    fun openBackups() {
        _state.update { it.copy(backups = emptyList(), backupPreview = null) }
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { listBackups(getApplication()) } }
                .onSuccess { list -> _state.update { it.copy(backups = list) } }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Failed to load backups") } }
        }
    }

    fun closeBackups() = _state.update { it.copy(backups = null, backupPreview = null) }

    fun previewBackup(backup: Backup) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { readBackup(getApplication(), backup) } }
                .onSuccess { content -> _state.update { it.copy(backupPreview = content) } }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Failed to read backup") } }
        }
    }

    fun dismissBackupPreview() = _state.update { it.copy(backupPreview = null) }

    fun restoreBackup(backup: Backup) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { restoreBackup(getApplication(), backup) } }
                .onSuccess {
                    refresh()
                    openBackups()
                }
                .onFailure { e -> _state.update { it.copy(message = e.message ?: "Restore failed") } }
        }
    }

    /** Write the current tasks as an .ics calendar file to [uri]. */
    fun exportIcs(uri: Uri) {
        val tasks = _state.value.tasks
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val ics = IcsExporter.toIcs(tasks)
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                        it.write(ics.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Cannot write the export file")
                }
            }.onFailure { e ->
                _state.update { it.copy(message = e.message ?: "Export failed") }
            }
        }
    }
}
