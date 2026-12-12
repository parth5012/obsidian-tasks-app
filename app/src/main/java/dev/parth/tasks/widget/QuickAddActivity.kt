package dev.parth.tasks.widget

import android.app.Activity
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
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

/** Small dialog-style activity opened from the widget's + button. */
class QuickAddActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var input: EditText
    private lateinit var saveButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.widget_quick_add)
        input = findViewById(R.id.widget_quick_add_input)
        saveButton = findViewById(R.id.widget_quick_add_save)

        findViewById<Button>(R.id.widget_quick_add_cancel).setOnClickListener { finish() }
        saveButton.setOnClickListener { addTask(input.text.toString()) }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addTask(input.text.toString())
                true
            } else {
                false
            }
        }
        input.requestFocus()
    }

    private fun addTask(title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            finish()
            return
        }
        saveButton.isEnabled = false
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
                            prependLine = TasksEditor.composeNewTask(trimmed, repo.defaultTag())
                        )
                    }.exceptionOrNull()?.let { it.message ?: getString(R.string.widget_error) }
                }
            }
            if (error == null) {
                TasksWidgetProvider.updateAll(this@QuickAddActivity)
                finish()
            } else {
                Toast.makeText(this@QuickAddActivity, error, Toast.LENGTH_LONG).show()
                saveButton.isEnabled = true
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
