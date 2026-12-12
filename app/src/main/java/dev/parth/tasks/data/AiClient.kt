package dev.parth.tasks.data

import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal client for the Pi agent worker: POST {endpoint}/chat with a bearer
 * token. Accepts either a Server-Sent-Events stream (`data: {"delta": ...}`)
 * or a plain JSON reply (`{"text": ...}`).
 */
class AiClient(private val endpoint: String, private val token: String) {

    /** One parsed SSE frame from the worker. */
    sealed class SseFrame {
        data class Delta(val text: String, val reset: Boolean = false) : SseFrame()
        data class Failure(val message: String) : SseFrame()
        data object Done : SseFrame()
    }

    /** Sends [prompt] and returns the full answer. Blocking: call on Dispatchers.IO. */
    fun chat(prompt: String, onDelta: (String) -> Unit = {}): String {
        val base = endpoint.trim().trimEnd('/')
        require(base.isNotEmpty()) { "Set the AI endpoint in Settings first" }
        val connection = (URL("$base/chat").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream, application/json")
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer ${token.trim()}")
        }
        try {
            connection.outputStream.use { out ->
                out.write(JSONObject().put("prompt", prompt).toString().toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val detail = if (body.isBlank()) "" else ": ${body.take(200)}"
                throw IllegalStateException("AI request failed ($code)$detail")
            }
            return if (connection.contentType.orEmpty().contains("text/event-stream")) {
                readSse(connection.inputStream.bufferedReader(), onDelta)
            } else {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val text = runCatching { JSONObject(body).optString("text") }.getOrDefault("")
                onDelta(text)
                text
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun readSse(reader: BufferedReader, onDelta: (String) -> Unit): String {
        val answer = StringBuilder()
        reader.useLines { lines ->
            for (line in lines) {
                when (val frame = parseSseLine(line)) {
                    null -> Unit
                    is SseFrame.Done -> return@useLines
                    is SseFrame.Failure -> throw IllegalStateException(frame.message)
                    is SseFrame.Delta -> {
                        if (frame.reset) answer.clear()
                        answer.append(frame.text)
                        onDelta(frame.text)
                    }
                }
            }
        }
        return answer.toString()
    }

    companion object {
        /**
         * One SSE line to a frame: null for lines with no payload, [SseFrame.Done]
         * for `[DONE]`. Exposed for tests.
         */
        fun parseSseLine(line: String): SseFrame? {
            if (!line.startsWith("data:")) return null
            val payload = line.removePrefix("data:").trim()
            if (payload == "[DONE]") return SseFrame.Done
            return runCatching {
                val json = JSONObject(payload)
                when {
                    json.has("error") -> {
                        val detail = json.optString("detail")
                        val message = json.getString("error") + if (detail.isBlank()) "" else ": $detail"
                        SseFrame.Failure(message)
                    }

                    json.has("delta") -> SseFrame.Delta(
                        text = json.getString("delta"),
                        reset = json.optBoolean("reset", false)
                    )

                    json.has("text") -> SseFrame.Delta(json.getString("text"))
                    else -> null
                }
            }.getOrNull()
        }
    }
}
