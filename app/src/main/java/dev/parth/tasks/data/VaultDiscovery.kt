package dev.parth.tasks.data

import android.os.Build
import android.os.Environment
import org.json.JSONObject
import java.io.File

data class ObsidianVault(val root: File, val name: String)

data class TaskFileCandidate(val file: File, val taskCount: Int, val openCount: Int)

data class DiscoveryResult(
    val vault: ObsidianVault,
    val taskFile: File,
    val globalFilter: String?,
    val matchingTasks: Int
) {
    fun relativePath(): String =
        runCatching { taskFile.relativeTo(vault.root).path }.getOrDefault(taskFile.name)
}

/**
 * Finds the Obsidian vault and the master task list on the device without any
 * manual setup, by reading Obsidian's own on-disk settings:
 *
 *  - a vault is any folder containing a `.obsidian` directory
 *  - the Tasks plugin global filter comes from
 *    `.obsidian/plugins/obsidian-tasks-plugin/data.json`
 *  - the task file is the markdown file with the most tasks matching it
 */
object VaultDiscovery {

    private const val MAX_DEPTH = 6
    private const val MAX_FILES = 20000
    private const val MAX_FILE_SIZE = 2L * 1024 * 1024

    fun canRequestAllFilesAccess(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    fun storageRoot(): File = Environment.getExternalStorageDirectory()

    fun findVaults(root: File, maxDepth: Int = MAX_DEPTH): List<ObsidianVault> {
        val out = mutableListOf<ObsidianVault>()
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || out.size >= 20) return
            val children = dir.listFiles() ?: return
            if (children.any { it.isDirectory && it.name == ".obsidian" }) {
                out += ObsidianVault(dir, dir.name)
                return
            }
            for (child in children) {
                if (!child.isDirectory) continue
                if (child.name.startsWith(".") || child.name == "Android") continue
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return out
    }

    /** The Tasks plugin global filter, e.g. "#todo", straight from Obsidian's config. */
    fun globalFilter(vault: ObsidianVault): String? {
        val data = File(vault.root, ".obsidian/plugins/obsidian-tasks-plugin/data.json")
        if (!data.isFile) return null
        return runCatching {
            JSONObject(data.readText()).optString("globalFilter").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun findTaskFiles(vault: ObsidianVault, globalFilter: String?): List<TaskFileCandidate> {
        val out = mutableListOf<TaskFileCandidate>()
        var scanned = 0
        fun walk(dir: File) {
            for (child in dir.listFiles() ?: emptyArray()) {
                if (scanned >= MAX_FILES) return
                val name = child.name
                if (child.isDirectory) {
                    if (name.startsWith(".") || name == "node_modules") continue
                    walk(child)
                } else if (name.endsWith(".md", ignoreCase = true) && !name.startsWith(".") &&
                    child.length() in 1..MAX_FILE_SIZE
                ) {
                    scanned++
                    val tasks = runCatching { TasksParser.parseFile(child.readText()) }
                        .getOrDefault(emptyList())
                    val matching =
                        if (globalFilter == null) tasks
                        else tasks.filter { it.raw.contains(globalFilter, ignoreCase = true) }
                    if (matching.isNotEmpty()) {
                        out += TaskFileCandidate(child, matching.size, matching.count { !it.isCompleted })
                    }
                }
            }
        }
        walk(vault.root)
        return out.sortedWith(
            compareByDescending<TaskFileCandidate> { it.openCount }
                .thenByDescending { it.taskCount }
        )
    }

    fun pickMaster(candidates: List<TaskFileCandidate>): File? {
        if (candidates.isEmpty()) return null
        val named = candidates.filter { it.file.name.contains("master task list", ignoreCase = true) }
        return (named.ifEmpty { candidates }).maxBy { it.openCount }.file
    }

    fun discover(root: File = storageRoot()): DiscoveryResult? {
        var best: DiscoveryResult? = null
        for (vault in findVaults(root)) {
            val filter = globalFilter(vault)
            val candidates = findTaskFiles(vault, filter)
            val master = pickMaster(candidates) ?: continue
            val count = candidates.firstOrNull { it.file == master }?.taskCount ?: 0
            val result = DiscoveryResult(vault, master, filter, count)
            if (best == null || result.matchingTasks > best!!.matchingTasks) best = result
        }
        return best
    }
}
