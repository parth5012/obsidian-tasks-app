package dev.parth.tasks.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.time.LocalDate

/**
 * Quick-capture notes stored as plain markdown bullets in the Obsidian vault.
 *
 * Ideas.md and Research.md live next to the task file. Every write goes through
 * [VaultRepository.applyEdits], so the file is re-read right before writing,
 * only the targeted bullet lines change and a backup of the old content is kept.
 * All functions are synchronous; callers run them on Dispatchers.IO.
 */
class NotesRepository(private val context: Context) {

    enum class Section(val title: String, val fileName: String) {
        IDEAS("Ideas", "Ideas.md"),
        RESEARCH("Research", "Research.md")
    }

    /** One bullet line. [index] is the line index in the markdown file. */
    data class Note(val index: Int, val text: String, val createdAt: LocalDate?)

    private val vault = VaultRepository(context)

    /** Every bullet line in the section file, in file order. Missing file -> empty list. */
    fun load(section: Section): List<Note> {
        val source = notesSource(section, create = false) ?: return emptyList()
        if (!exists(source)) return emptyList()
        return vault.read(source)
            .split("\n")
            .mapIndexedNotNull { index, line -> parseNote(line, index) }
    }

    /** Appends `- text` as a new bullet, creating the section file if needed. */
    fun add(section: Section, text: String) {
        val body = text.trim().replace('\n', ' ').replace('\r', ' ')
        if (body.isEmpty()) return
        val source = notesSource(section, create = true)
            ?: throw IllegalStateException("Cannot create ${section.fileName}. Check vault access.")
        vault.applyEdits(source, appendLine = "- $body")
    }

    /** Removes exactly the bullet line [note] points at. */
    fun delete(section: Section, note: Note) {
        val source = notesSource(section, create = false)
            ?: throw IllegalStateException("${section.fileName} is not available.")
        val line = vault.read(source)
            .split("\n")
            .getOrNull(note.index)
            ?.takeIf { isBullet(it) }
            ?: throw IllegalStateException("Note changed on disk. Refresh and try again.")
        vault.applyEdits(source, listOf(LineEdit(line, note.index) { null }))
    }

    // ---- file location ----------------------------------------------------

    private fun notesSource(section: Section, create: Boolean): TaskSource? {
        val taskSource = vault.source() ?: return null
        return when (taskSource) {
            is TaskSource.Direct -> {
                val parent = taskSource.file.parentFile ?: return null
                val file = File(parent, section.fileName)
                if (create && !file.isFile) {
                    parent.mkdirs()
                    file.writeText(initialContent(section))
                }
                TaskSource.Direct(file)
            }

            is TaskSource.Saf -> {
                val parent = safParent(taskSource.uri) ?: return null
                var doc = parent.findFile(section.fileName)
                if (doc == null && create) {
                    doc = runCatching { parent.createFile("text/markdown", section.fileName) }.getOrNull()
                        ?: runCatching { parent.createFile("text/plain", section.fileName) }.getOrNull()
                    if (doc != null) {
                        if (doc.name != section.fileName) doc.renameTo(section.fileName)
                        context.contentResolver.openOutputStream(doc.uri, "wt")
                            ?.use { it.write(initialContent(section).toByteArray(Charsets.UTF_8)) }
                    }
                }
                doc?.let { TaskSource.Saf(it.uri, it.name ?: section.fileName) }
            }
        }
    }

    /** The directory holding the task file, resolved through SAF when needed. */
    private fun safParent(uri: Uri): DocumentFile? {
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

    private fun exists(source: TaskSource): Boolean = when (source) {
        is TaskSource.Direct -> source.file.isFile
        is TaskSource.Saf -> DocumentFile.fromSingleUri(context, source.uri)?.exists() == true
    }

    private fun initialContent(section: Section): String = "# ${section.title}\n"

    // ---- parsing ----------------------------------------------------------

    private fun isBullet(line: String): Boolean = BULLET.matches(line.removeSuffix("\r"))

    private fun parseNote(line: String, index: Int): Note? {
        val match = BULLET.matchEntire(line.removeSuffix("\r")) ?: return null
        var body = match.groupValues[2]
        var createdAt: LocalDate? = null

        LEADING_DATE.find(body)?.let { date ->
            createdAt = parseDate(date.groupValues[1])
            body = body.replaceRange(date.range, "")
        }
        EMOJI_DATE.find(body)?.let { date ->
            if (createdAt == null) createdAt = parseDate(date.groupValues[1])
            body = body.replaceRange(date.range, "")
        }

        return Note(index = index, text = body.trim(), createdAt = createdAt)
    }

    private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

    private companion object {
        val BULLET = Regex("""^(\s*)- (.*)$""")
        val LEADING_DATE = Regex("""^\[(\d{4}-\d{2}-\d{2})\]\s*""")
        val EMOJI_DATE = Regex("""\s*➕\s*(\d{4}-\d{2}-\d{2})""")
    }
}
