package dev.parth.tasks.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MarkdownFile(val name: String, val relativePath: String, val uri: Uri)

/** Where the task file lives: auto-discovered on storage, or picked via SAF. */
sealed class TaskSource {
    abstract val displayName: String
    abstract val detail: String

    data class Direct(val file: File) : TaskSource() {
        override val displayName: String get() = file.name
        override val detail: String get() = file.parentFile?.path ?: ""
    }

    data class Saf(val uri: Uri, override val displayName: String) : TaskSource() {
        override val detail: String get() = "Selected through the folder picker"
    }
}

/**
 * A single line edit, applied to the file content as it exists on disk right
 * before writing. [originalLine] identifies the target line; [lineIndex] is the
 * preferred position. Returning null from [transform] deletes the line.
 */
class LineEdit(
    val originalLine: String,
    val lineIndex: Int,
    val transform: (String) -> String?
)

/**
 * Reads and writes the task file, either directly on shared storage (with
 * "All files access", after auto-discovery) or through SAF as a fallback.
 */
class VaultRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("tasks_settings", Context.MODE_PRIVATE)

    fun source(): TaskSource? {
        prefs.getString(KEY_DIRECT_PATH, null)?.let { path ->
            val file = File(path)
            if (file.isFile) return TaskSource.Direct(file)
        }
        val uri = prefs.getString(KEY_FILE, null)?.let(Uri::parse) ?: return null
        val name = prefs.getString(KEY_FILE_NAME, null) ?: uri.lastPathSegment ?: "tasks.md"
        return TaskSource.Saf(uri, name)
    }

    fun saveDirectSource(file: File) {
        prefs.edit()
            .putString(KEY_DIRECT_PATH, file.absolutePath)
            .remove(KEY_FILE)
            .remove(KEY_FILE_NAME)
            .apply()
    }

    fun clearDirectSource() {
        prefs.edit().remove(KEY_DIRECT_PATH).apply()
    }

    fun vaultUri(): Uri? = prefs.getString(KEY_VAULT, null)?.let(Uri::parse)
    fun vaultName(): String? = prefs.getString(KEY_VAULT_NAME, null)
    fun defaultTag(): String = prefs.getString(KEY_DEFAULT_TAG, "#todo") ?: "#todo"

    fun defaultTomorrow(): Boolean = prefs.getBoolean(KEY_DEFAULT_TOMORROW, false)

    fun saveDefaultTomorrow(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEFAULT_TOMORROW, enabled).apply()
    }

    /** Scheduled date for newly created tasks, when the default-date setting is on. */
    fun defaultNewTaskDate(): java.time.LocalDate? =
        if (defaultTomorrow()) java.time.LocalDate.now().plusDays(1) else null

    fun aiEndpoint(): String = prefs.getString(KEY_AI_ENDPOINT, "") ?: ""
    fun aiToken(): String = prefs.getString(KEY_AI_TOKEN, "") ?: ""

    fun saveAiEndpoint(value: String) {
        prefs.edit().putString(KEY_AI_ENDPOINT, value).apply()
    }

    fun saveAiToken(value: String) {
        prefs.edit().putString(KEY_AI_TOKEN, value).apply()
    }

    fun briefingEnabled(): Boolean = prefs.getBoolean(KEY_BRIEFING_ENABLED, false)

    fun saveBriefingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BRIEFING_ENABLED, enabled).apply()
    }

    /** Last day a briefing was generated, so it runs once per day. */
    fun lastBriefingDate(): java.time.LocalDate? =
        prefs.getString(KEY_BRIEFING_LAST, null)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }

    fun saveLastBriefingDate(date: java.time.LocalDate) {
        prefs.edit().putString(KEY_BRIEFING_LAST, date.toString()).apply()
    }

    fun saveVault(uri: Uri, name: String?) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        prefs.edit()
            .putString(KEY_VAULT, uri.toString())
            .putString(KEY_VAULT_NAME, name)
            .apply()
    }

    fun saveSafSource(uri: Uri, name: String) {
        prefs.edit()
            .putString(KEY_FILE, uri.toString())
            .putString(KEY_FILE_NAME, name)
            .remove(KEY_DIRECT_PATH)
            .apply()
    }

    fun saveDefaultTag(tag: String) {
        prefs.edit().putString(KEY_DEFAULT_TAG, tag).apply()
    }

    fun listMarkdownFiles(vaultUri: Uri): List<MarkdownFile> {
        val root = DocumentFile.fromTreeUri(context, vaultUri) ?: return emptyList()
        val out = mutableListOf<MarkdownFile>()
        walk(root, "", out, 0)
        return out.sortedBy { it.relativePath.lowercase() }
    }

    private fun walk(dir: DocumentFile, prefix: String, out: MutableList<MarkdownFile>, depth: Int) {
        if (depth > 8) return
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (child.isDirectory) {
                if (name.startsWith(".")) continue
                walk(child, "$prefix$name/", out, depth + 1)
            } else if (name.endsWith(".md", ignoreCase = true)) {
                out += MarkdownFile(name, "$prefix$name", child.uri)
            }
        }
    }

    fun read(source: TaskSource): String = when (source) {
        is TaskSource.Direct -> source.file.readText()
        is TaskSource.Saf -> context.contentResolver.openInputStream(source.uri)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IllegalStateException("Cannot read ${source.displayName}")
    }

    private fun write(source: TaskSource, content: String) {
        when (source) {
            is TaskSource.Direct -> source.file.writeText(content)
            is TaskSource.Saf -> context.contentResolver.openOutputStream(source.uri, "wt")
                ?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("Cannot write ${source.displayName}")
        }
    }

    /**
     * Re-reads the file, applies [edits] to the current content (so changes made
     * meanwhile by Obsidian or Sync are never clobbered), optionally inserts
     * [prependLine] at the top of the task list or appends [appendLine] at the
     * end, backs up the old content and writes the result.
     */
    fun applyEdits(
        source: TaskSource,
        edits: List<LineEdit> = emptyList(),
        appendLine: String? = null,
        prependLine: String? = null
    ): String {
        val current = read(source)
        val lines = current.split("\n").toMutableList()

        for (edit in edits) {
            val index = findLine(lines, edit)
            if (index < 0) throw IllegalStateException(
                "Task changed on disk. Your edit was not saved. Refresh and try again."
            )
            val result = edit.transform(lines[index])
            if (result == null) lines.removeAt(index) else lines[index] = result
        }

        val eol = if (current.contains("\r\n")) "\r" else ""
        if (prependLine != null) {
            lines.add(TasksEditor.taskInsertIndex(lines), prependLine + eol)
        }
        if (appendLine != null) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add(appendLine + eol)
        }

        val updated = lines.joinToString("\n")
        if (updated != current) {
            backup(current)
            write(source, updated)
            notifyWidgets()
        }
        return updated
    }

    /**
     * Inserts [newLines] directly after the first line equal to [anchorLine],
     * after re-reading the file. Backs up the old content first.
     * Throws [IllegalStateException] when the anchor line is gone.
     */
    fun insertLinesAfter(source: TaskSource, anchorLine: String, newLines: List<String>): String {
        val current = read(source)
        val lines = current.split("\n").toMutableList()
        val index = lines.indexOf(anchorLine)
        if (index < 0) throw IllegalStateException(
            "Task changed on disk. Your edit was not saved. Refresh and try again."
        )
        val eol = if (current.contains("\r\n")) "\r" else ""
        lines.addAll(index + 1, newLines.map { it + eol })
        val updated = lines.joinToString("\n")
        backup(current)
        write(source, updated)
        notifyWidgets()
        return updated
    }

    /**
     * Replaces the whole task file with [content], after re-reading and backing
     * up what is currently on disk. Used when restoring a backup.
     *
     * Throws [IllegalStateException] when no task source is configured.
     */
    fun restoreContent(content: String): String {
        val source = source() ?: throw IllegalStateException(
            "No task file is configured. Choose your vault or task file in Settings first."
        )
        val current = read(source)
        if (current != content) {
            backup(current)
            write(source, content)
            notifyWidgets()
        }
        return content
    }

    private fun findLine(lines: List<String>, edit: LineEdit): Int {
        if (edit.lineIndex < lines.size && lines[edit.lineIndex] == edit.originalLine) return edit.lineIndex
        return lines.indexOf(edit.originalLine)
    }

    private fun notifyWidgets() {
        context.sendBroadcast(Intent(ACTION_WIDGET_REFRESH).setPackage(context.packageName))
    }

    private fun backup(content: String) {
        runCatching {
            val dir = File(context.filesDir, "backups").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            File(dir, "$stamp.md").writeText(content)
            dir.listFiles()?.sortedByDescending { it.name }?.drop(10)?.forEach { it.delete() }
        }
    }

    private companion object {
        const val ACTION_WIDGET_REFRESH = "dev.parth.tasks.WIDGET_REFRESH"
        const val KEY_VAULT = "vault_uri"
        const val KEY_VAULT_NAME = "vault_name"
        const val KEY_FILE = "task_file_uri"
        const val KEY_FILE_NAME = "task_file_name"
        const val KEY_DIRECT_PATH = "task_file_path"
        const val KEY_DEFAULT_TAG = "default_tag"
        const val KEY_DEFAULT_TOMORROW = "default_tomorrow"
        const val KEY_AI_ENDPOINT = "ai_endpoint"
        const val KEY_AI_TOKEN = "ai_token"
        const val KEY_BRIEFING_ENABLED = "briefing_enabled"
        const val KEY_BRIEFING_LAST = "briefing_last_date"
    }
}
