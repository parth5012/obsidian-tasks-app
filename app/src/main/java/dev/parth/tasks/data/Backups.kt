package dev.parth.tasks.data

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * One snapshot of the task file kept in filesDir/backups. [savedAt] is parsed
 * from the file name ("yyyyMMdd-HHmmss.md"), falling back to the file's last
 * modified time when the name does not carry a timestamp.
 */
data class Backup(val name: String, val savedAt: LocalDateTime?, val sizeBytes: Long)

private const val BACKUP_DIR = "backups"

private val STAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

private fun backupDir(context: Context): File = File(context.filesDir, BACKUP_DIR)

private fun parseSavedAt(file: File): LocalDateTime? {
    val fromName = runCatching { LocalDateTime.parse(file.nameWithoutExtension, STAMP_FORMAT) }.getOrNull()
    return fromName ?: runCatching {
        Instant.ofEpochMilli(file.lastModified()).atZone(ZoneId.systemDefault()).toLocalDateTime()
    }.getOrNull()
}

/** All backups on disk, newest first. */
fun list(context: Context): List<Backup> =
    backupDir(context).listFiles()
        .orEmpty()
        .filter { it.isFile && it.name.endsWith(".md", ignoreCase = true) }
        .map { file ->
            Backup(name = file.name, savedAt = parseSavedAt(file), sizeBytes = file.length())
        }
        .sortedWith(compareByDescending<Backup> { it.savedAt }.thenByDescending { it.name })

/** Reads the markdown content of [backup]. */
fun read(context: Context, backup: Backup): String {
    val file = File(backupDir(context), backup.name)
    check(file.isFile) { "Backup ${backup.name} is no longer available." }
    return file.readText()
}

/**
 * Writes [backup] back over the current task file. The current content is
 * backed up first by [VaultRepository.restoreContent].
 *
 * Throws [IllegalStateException] when no task source is configured.
 */
fun restore(context: Context, backup: Backup): String =
    VaultRepository(context).restoreContent(read(context, backup))
