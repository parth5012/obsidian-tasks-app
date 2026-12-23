package dev.parth.tasks.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.time.LocalDate

/**
 * Moves completed task lines from the task file into a sibling archive file
 * ("tasks.md" -> "tasks Archive.md").
 *
 * The archive is written first, then the lines are removed from the task file
 * with one [VaultRepository.applyEdits] call. A failed archive write therefore
 * never loses a task. The task file is still backed up by applyEdits.
 *
 * All functions are synchronous; callers run them on Dispatchers.IO.
 */
object Archive {

    private const val HEADER_PREFIX = "## Archived "

    /** "tasks.md" -> "tasks Archive.md". A name without ".md" is kept as is. */
    fun archiveFileName(taskFileName: String): String {
        val name = taskFileName.trim()
        val base = if (name.endsWith(".md", ignoreCase = true)) name.dropLast(3) else name
        return "$base Archive.md"
    }

    /**
     * Archives every completed (done or cancelled) task line.
     *
     * Returns the number of archived lines, or 0 when nothing is completed.
     * Throws [IllegalStateException] when no task file is configured or the
     * archive file cannot be created or written.
     */
    fun archiveCompleted(context: Context): Int {
        val vault = VaultRepository(context)
        val source = vault.source() ?: throw IllegalStateException(
            "No task file is configured. Choose your vault or task file in Settings first."
        )

        val completed = TasksParser.parseFile(vault.read(source)).filter { it.isCompleted }
        if (completed.isEmpty()) return 0

        val archiveName = archiveFileName(source.displayName)
        val target = archiveSource(context, source, create = true)
            ?: throw IllegalStateException("Cannot create $archiveName. Check vault access.")

        val old = readArchive(context, target)
        val today = LocalDate.now().toString()
        val eol = if (old.contains("\r\n")) "\r" else ""

        val chunk = StringBuilder()
        if (old.isNotEmpty() && !old.endsWith("\n")) chunk.append(eol).append("\n")
        if (lastHeaderDate(old) != today) {
            if (old.isNotBlank()) chunk.append(eol).append("\n")
            chunk.append(HEADER_PREFIX).append(today).append(eol).append("\n")
        }
        for (task in completed) {
            chunk.append(task.raw.removeSuffix("\r")).append(eol).append("\n")
        }
        writeArchive(context, target, old + chunk)

        vault.applyEdits(source, completed.map { LineEdit(it.raw, it.lineIndex) { null } })
        return completed.size
    }

    /** Number of task lines ("- [") in the archive file. 0 when it is missing. */
    fun archivedCount(context: Context): Int {
        val taskSource = VaultRepository(context).source() ?: return 0
        val source = archiveSource(context, taskSource, create = false) ?: return 0
        return readArchive(context, source)
            .split("\n")
            .count { it.removeSuffix("\r").trimStart().startsWith("- [") }
    }

    // ---- file location ----------------------------------------------------

    /** The archive document next to the task file, resolved like NotesRepository does. */
    private fun archiveSource(context: Context, taskSource: TaskSource, create: Boolean): TaskSource? {
        val fileName = archiveFileName(taskSource.displayName)
        return when (taskSource) {
            is TaskSource.Direct -> {
                val parent = taskSource.file.parentFile ?: return null
                val file = File(parent, fileName)
                if (create && !file.isFile) {
                    parent.mkdirs()
                    file.writeText("")
                }
                TaskSource.Direct(file)
            }

            is TaskSource.Saf -> {
                val parent = safParent(context, taskSource.uri) ?: return null
                var doc = parent.findFile(fileName)
                if (doc == null && create) {
                    doc = runCatching { parent.createFile("text/markdown", fileName) }.getOrNull()
                        ?: runCatching { parent.createFile("text/plain", fileName) }.getOrNull()
                    if (doc != null && doc.name != fileName) doc.renameTo(fileName)
                }
                doc?.let { TaskSource.Saf(it.uri, it.name ?: fileName) }
            }
        }
    }

    /** The directory holding the task file, resolved through SAF when needed. */
    private fun safParent(context: Context, uri: Uri): DocumentFile? {
        DocumentFile.fromSingleUri(context, uri)?.parentFile?.let { return it }
        val authority = uri.authority ?: return null
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val parentId = documentId.substringBeforeLast('/', "")
        if (parentId.isEmpty()) return null
        val treeId = runCatching {
            if (DocumentsContract.isTreeUri(uri)) DocumentsContract.getTreeDocumentId(uri) else parentId
        }.getOrDefault(parentId)
        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, treeId)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        return DocumentFile.fromSingleUri(context, parentUri)?.takeIf { it.isDirectory }
    }

    // ---- read / write -----------------------------------------------------

    private fun readArchive(context: Context, source: TaskSource): String = when (source) {
        is TaskSource.Direct -> if (source.file.isFile) source.file.readText() else ""
        is TaskSource.Saf -> runCatching {
            context.contentResolver.openInputStream(source.uri)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: ""
    }

    private fun writeArchive(context: Context, source: TaskSource, content: String) {
        when (source) {
            is TaskSource.Direct -> source.file.writeText(content)
            is TaskSource.Saf -> context.contentResolver.openOutputStream(source.uri, "wt")
                ?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("Cannot write ${source.displayName}")
        }
    }

    /** Date of the last "## Archived <date>" header, or null when there is none. */
    private fun lastHeaderDate(content: String): String? =
        content.split("\n")
            .map { it.removeSuffix("\r").trim() }
            .lastOrNull { it.startsWith(HEADER_PREFIX) }
            ?.removePrefix(HEADER_PREFIX)
            ?.trim()
}
