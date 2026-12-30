package ai.virus.mobile.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash-resilient append-only Diagnostics 2.0 journal.
 * Stores text and JSONL in app-private storage. Prompt and response contents are never recorded.
 */
class InferenceJournal(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "inference-journal.txt")
    private val jsonlFile = File(appContext.filesDir, "inference-journal.jsonl")
    private val snapshotter = DiagnosticsSnapshot(appContext)

    @Synchronized
    fun append(modelName: String, result: String, status: String) {
        appendEvent(result, modelName, status)
    }

    @Synchronized
    fun appendEvent(event: String, modelName: String, status: String) {
        val now = Date()
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(now)
        fun safe(value: String) = value.replace('\\n', ' ').replace('\\r', ' ')
        val snapshot = runCatching { snapshotter.capture(status) }
            .getOrElse { JSONObject().put("snapshot_error", it.message ?: it.javaClass.simpleName) }
        val record = "[$timestamp] Событие: ${safe(event)}\\n" +
            "Модель: ${safe(modelName)}\\nДиагностика: ${safe(status)}\\n" +
            "Снимок: ${snapshot.toString()}\\n---\\n"
        val jsonEvent = JSONObject()
            .put("timestamp", timestamp)
            .put("event", event)
            .put("model", modelName)
            .put("status", status)
            .put("telemetry", snapshot)
        try {
            FileOutputStream(file, true).use { stream ->
                stream.write(record.toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
            FileOutputStream(jsonlFile, true).use { stream ->
                stream.write((jsonEvent.toString() + "\\n").toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
        } catch (error: Exception) {
            android.util.Log.e("VIRUS-JOURNAL", "Не удалось сохранить событие диагностики", error)
            throw error
        }
    }

    @Synchronized
    fun appendProcessExit(timestampMs: Long, reason: Int, description: String?, pssKb: Long, rssKb: Long, importance: Int) {
        val marker = "EXIT_TIMESTAMP_MS=$timestampMs"
        val existing = runCatching { if (file.exists()) file.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        if (existing.contains(marker)) return
        val details = "$marker reason=$reason description=${description ?: "нет описания"} pss_kb=$pssKb rss_kb=$rssKb importance=$importance"
        appendEvent("APP_PREVIOUS_PROCESS_EXIT", "Android system", details)
    }

    /** Marks a request left unfinished by process death or an earlier crash. */
    @Synchronized
    fun recoverInterruptedRun() {
        if (!file.exists()) return
        val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        val lastStart = content.lastIndexOf("Событие: RUN_START")
        val lastFinish = maxOf(
            content.lastIndexOf("Событие: RUN_FINISH"),
            content.lastIndexOf("Событие: RUN_ERROR"),
            content.lastIndexOf("Событие: RUN_CANCELLED"),
            content.lastIndexOf("Событие: APP_RECOVERED_AFTER_UNFINISHED_RUN")
        )
        if (lastStart >= 0 && lastStart > lastFinish) {
            appendEvent("APP_RECOVERED_AFTER_UNFINISHED_RUN", "unknown",
                "Предыдущий процесс завершился до записи результата. Последний статус см. выше.")
        }
    }

    @Synchronized
    fun read(): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""

    @Synchronized
    fun readJsonReport(): String {
        val events = JSONArray()
        if (jsonlFile.exists()) {
            jsonlFile.forEachLine(Charsets.UTF_8) { line ->
                if (line.isNotBlank()) runCatching { events.put(JSONObject(line)) }
            }
        }
        val latest = if (events.length() > 0) events.optJSONObject(events.length() - 1) else null
        return JSONObject()
            .put("report_schema", "virus-diagnostics-2.0")
            .put("generated_at", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date()))
            .put("event_count", events.length())
            .put("latest_telemetry", latest?.optJSONObject("telemetry") ?: JSONObject())
            .put("events", events)
            .toString(2)
    }

    @Synchronized
    fun clear() {
        if (file.exists()) file.delete()
        if (jsonlFile.exists()) jsonlFile.delete()
    }
}
