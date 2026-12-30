package ai.virus.mobile.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Crash-resilient Diagnostics 2.0 journal; prompt and response content are never stored. */
class InferenceJournal(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "inference-journal.txt")
    private val jsonlFile = File(appContext.filesDir, "inference-journal.jsonl")
    private val snapshotter = DiagnosticsSnapshot(appContext)

    @Synchronized fun append(modelName: String, result: String, status: String) = appendEvent(result, modelName, status)

    @Synchronized fun appendEvent(event: String, modelName: String, status: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date())
        fun safe(value: String) = value.replace('\n', ' ').replace('\r', ' ')
        val snapshot = runCatching { snapshotter.capture(status) }
            .getOrElse { JSONObject().put("snapshot_error", it.message ?: it.javaClass.simpleName) }
        val record = "[$timestamp] Event: ${safe(event)}\nModel: ${safe(modelName)}\nStatus: ${safe(status)}\nTelemetry: $snapshot\n---\n"
        val jsonEvent = JSONObject().put("timestamp", timestamp).put("event", event)
            .put("model", modelName).put("status", status).put("telemetry", snapshot)
        try {
            FileOutputStream(file, true).use { it.write(record.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            FileOutputStream(jsonlFile, true).use { it.write((jsonEvent.toString() + "\n").toByteArray(Charsets.UTF_8)); it.fd.sync() }
        } catch (error: Exception) {
            android.util.Log.e("VIRUS-JOURNAL", "Failed to persist diagnostics event", error)
            throw error
        }
    }

    @Synchronized fun appendProcessExit(timestampMs: Long, reason: Int, description: String?, pssKb: Long, rssKb: Long, importance: Int) {
        val marker = "EXIT_TIMESTAMP_MS=$timestampMs"
        val existing = runCatching { if (file.exists()) file.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        if (existing.contains(marker)) return
        appendEvent("APP_PREVIOUS_PROCESS_EXIT", "Android system", "$marker reason=$reason description=${description ?: "no description"} pss_kb=$pssKb rss_kb=$rssKb importance=$importance")
    }

    @Synchronized fun recoverInterruptedRun() {
        if (!file.exists()) return
        val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        val lastStart = content.lastIndexOf("Event: RUN_START")
        val lastFinish = maxOf(content.lastIndexOf("Event: RUN_FINISH"), content.lastIndexOf("Event: RUN_ERROR"),
            content.lastIndexOf("Event: RUN_CANCELLED"), content.lastIndexOf("Event: APP_RECOVERED_AFTER_UNFINISHED_RUN"))
        if (lastStart >= 0 && lastStart > lastFinish) appendEvent("APP_RECOVERED_AFTER_UNFINISHED_RUN", "unknown",
            "Previous process ended before recording a result; inspect preceding status events.")
    }

    @Synchronized fun read(): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""

    @Synchronized fun readJsonReport(): String {
        val events = JSONArray()
        if (jsonlFile.exists()) jsonlFile.forEachLine(Charsets.UTF_8) { line ->
            if (line.isNotBlank()) runCatching { events.put(JSONObject(line)) }
        }
        val latest = if (events.length() > 0) events.optJSONObject(events.length() - 1) else null
        return JSONObject().put("report_schema", "virus-diagnostics-2.0")
            .put("generated_at", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date()))
            .put("event_count", events.length())
            .put("latest_telemetry", latest?.optJSONObject("telemetry") ?: JSONObject())
            .put("events", events).toString(2)
    }

    @Synchronized fun clear() { file.delete(); jsonlFile.delete() }
}