package dev.parth.tasks.capture

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import dev.parth.tasks.R
import dev.parth.tasks.data.TasksEditor
import dev.parth.tasks.data.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible activity behind the share sheet and the text-selection menu.
 * Appends the shared text as a new task and finishes; the only UI is a Toast.
 */
class CaptureActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = incomingText(intent)
        if (text == null) {
            toast("Nothing to capture", Toast.LENGTH_SHORT)
            finish()
            return
        }
        capture(text)
    }

    /** ACTION_SEND (text/plain) or ACTION_PROCESS_TEXT, normalized to one line. */
    private fun incomingText(intent: Intent?): String? {
        if (intent == null) return null
        val raw: CharSequence? = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            else -> null
        }
        return raw?.toString()?.replace(WHITESPACE, " ")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun capture(text: String) {
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                val repo = VaultRepository(applicationContext)
                val source = repo.source()
                if (source == null) {
                    getString(R.string.widget_no_source)
                } else {
                    runCatching {
                        repo.applyEdits(
                            source,
                            appendLine = null,
                            prependLine = TasksEditor.composeNewTask(text, repo.defaultTag())
                        )
                    }.exceptionOrNull()?.let { it.message ?: "Could not add task" }
                }
            }
            if (error == null) {
                toast("Added to Tasks", Toast.LENGTH_SHORT)
            } else {
                toast(error, Toast.LENGTH_LONG)
            }
            finish()
        }
    }

    private fun toast(message: String, duration: Int) {
        Toast.makeText(this, message, duration).show()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
