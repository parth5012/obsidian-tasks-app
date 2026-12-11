package dev.parth.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultDiscoveryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun obsidianVault(dir: File, filter: String? = "#todo") {
        File(dir, ".obsidian/plugins/obsidian-tasks-plugin").mkdirs()
        if (filter != null) {
            File(dir, ".obsidian/plugins/obsidian-tasks-plugin/data.json")
                .writeText("""{"globalFilter":"$filter","removeGlobalFilter":false}""")
        }
    }

    @Test
    fun `finds vaults by obsidian marker`() {
        val storage = tmp.newFolder("storage")
        val vaultDir = File(storage, "Documents/Obsidian/MyVault")
        obsidianVault(vaultDir)
        File(storage, "Documents/NotAVault").mkdirs()

        val found = VaultDiscovery.findVaults(storage)

        assertEquals(1, found.size)
        assertEquals("MyVault", found[0].name)
    }

    @Test
    fun `reads global filter from tasks plugin settings`() {
        val vaultDir = tmp.newFolder("v1")
        obsidianVault(vaultDir, "#task")

        assertEquals("#task", VaultDiscovery.globalFilter(ObsidianVault(vaultDir, "v1")))
    }

    @Test
    fun `missing settings file means no filter`() {
        val vaultDir = tmp.newFolder("v2")
        assertNull(VaultDiscovery.globalFilter(ObsidianVault(vaultDir, "v2")))
    }

    @Test
    fun `picks master task list with most open tasks`() {
        val vaultDir = tmp.newFolder("v3")
        File(vaultDir, "Inbox.md").writeText("- [ ] #todo one\n")
        File(vaultDir, "Master Task List.md").writeText("- [ ] #todo a\n- [ ] #todo b\n- [x] #todo c\n")

        val vault = ObsidianVault(vaultDir, "v3")
        val candidates = VaultDiscovery.findTaskFiles(vault, "#todo")

        assertEquals("Master Task List.md", VaultDiscovery.pickMaster(candidates)?.name)
    }

    @Test
    fun `ignores markdown without matching tasks`() {
        val vaultDir = tmp.newFolder("v4")
        File(vaultDir, "notes.md").writeText("# Just notes\n")
        File(vaultDir, "tasks.md").writeText("- [ ] #todo real task\n")

        val candidates = VaultDiscovery.findTaskFiles(ObsidianVault(vaultDir, "v4"), "#todo")

        assertEquals(1, candidates.size)
        assertEquals("tasks.md", candidates[0].file.name)
    }

    @Test
    fun `discover finds vault master file and filter`() {
        val storage = tmp.newFolder("storage2")
        val vaultDir = File(storage, "Documents/Obsidian/Personal")
        obsidianVault(vaultDir)
        File(vaultDir, "raw").mkdirs()
        File(vaultDir, "raw/Master Task List.md").writeText("- [ ] #todo one\n- [ ] #todo two\n")

        val result = VaultDiscovery.discover(storage)

        assertNotNull(result)
        assertEquals("Personal", result!!.vault.name)
        assertEquals("raw/Master Task List.md", result.relativePath())
        assertEquals("#todo", result.globalFilter)
    }
}
