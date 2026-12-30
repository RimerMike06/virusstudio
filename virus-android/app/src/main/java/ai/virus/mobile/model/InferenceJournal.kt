package ai.virus.mobile.model

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash-resilient append-only journal stored in the app's private files directory.
 * Each event is synchronously flushed to disk; prompts and generated answers are never stored.
 */
class InferenceJournal(context: Context) {
    private val file = File(context.filesDir, "inference-journal.txt")

    @Synchronized
    fun append(modelName: String, result: String, status: String) {
        appendEvent(result, modelName, status)
    }

    @Synchronized
    fun appendEvent(event: String, modelName: String, status: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        fun safe(value: String) = value.replace('\n', ' ').replace('\r', ' ')
        val record = "[$timestamp] Событие: ${safe(event)}\n" +
            "Модель: ${safe(modelName)}\nДиагностика: ${safe(status)}\n---\n"
        try {
            FileOutputStream(file, true).use { stream ->
                stream.write(record.toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
        } catch (error: Exception) {
            android.util.Log.e("VIRUS-JOURNAL", "Не удалось сохранить событие дневника", error)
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
        // Recovery itself closes the interrupted run. Without this marker,
        // every subsequent app launch would append another recovery event.
        val lastFinish = maxOf(
            content.lastIndexOf("Событие: RUN_FINISH"),
            content.lastIndexOf("Событие: RUN_ERROR"),
            content.lastIndexOf("Событие: RUN_CANCELLED"),
            content.lastIndexOf("Событие: APP_RECOVERED_AFTER_UNFINISHED_RUN")
        )
        if (lastStart >= 0 && lastStart > lastFinish) {
            appendEvent("APP_RECOVERED_AFTER_UNFINISHED_RUN", "unknown", "Предыдущий процесс завершился до записи результата. Последний статус см. выше.")
        }
    }

    @Synchronized
    fun read(): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""

    @Synchronized
    fun clear() {
        if (file.exists()) file.delete()
    }
}
