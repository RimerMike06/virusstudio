package ai.virus.mobile.model

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Crash-resilient append-only journal stored in the app's private files directory.
 * Prompts and generated answers are never stored.
 */
class InferenceJournal(private val context: Context) {
    private val file = File(context.filesDir, "inference-journal.txt")
    private val jsonFile = File(context.filesDir, "inference-journal.jsonl")

    init {
        repairJournalFiles()
    }

    /**
     * JSONL is the canonical event stream. Drop only an incomplete trailing record,
     * then rebuild the human-readable TXT mirror so a process death between writes
     * cannot leave the two exported views permanently out of sync.
     */
    @Synchronized
    private fun repairJournalFiles() {
        try {
            if (!jsonFile.exists()) return
            val bytes = jsonFile.readBytes()
            val lastNewline = bytes.indexOfLast { it == '\n'.code.toByte() }
            val validLength = lastNewline + 1
            if (validLength < bytes.size) {
                FileOutputStream(jsonFile, false).use { stream ->
                    if (validLength > 0) stream.write(bytes, 0, validLength)
                    stream.fd.sync()
                }
            }
            val rebuilt = buildString {
                jsonFile.forEachLine(Charsets.UTF_8) { line ->
                    if (line.isNotBlank()) {
                        val event = JSONObject(line)
                        append('[').append(event.optString("timestamp")).append("] Событие: ")
                            .append(event.optString("event")).append('\n')
                        append("Модель: ").append(event.optString("model")).append('\n')
                        append("Диагностика: ").append(event.optString("status")).append('\n')
                        append("---\n")
                    }
                }
            }
            val temp = File(context.filesDir, "inference-journal.txt.tmp")
            FileOutputStream(temp, false).use { stream ->
                stream.write(rebuilt.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (file.exists() && !file.delete()) error("Не удалось заменить TXT-журнал")
            if (!temp.renameTo(file)) {
                FileOutputStream(file, false).use { stream ->
                    stream.write(temp.readBytes())
                    stream.fd.sync()
                }
                temp.delete()
            }
        } catch (error: Exception) {
            android.util.Log.e("VIRUS-JOURNAL", "Не удалось восстановить журналы диагностики", error)
        }
    }

    @Synchronized
    fun append(modelName: String, result: String, status: String) {
        appendEvent(result, modelName, status)
    }

    @Synchronized
    fun appendEvent(event: String, modelName: String, status: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date())
        fun safe(value: String) = value.replace('\n', ' ').replace('\r', ' ')
        val cleanEvent = safe(event)
        val cleanModel = safe(modelName)
        val cleanStatus = safe(status)
        val record = "[$timestamp] Событие: $cleanEvent\nМодель: $cleanModel\nДиагностика: $cleanStatus\n---\n"
        val jsonRecord = JSONObject()
            .put("timestamp", timestamp)
            .put("event", cleanEvent)
            .put("model", cleanModel)
            .put("status", cleanStatus)
            .toString() + "\n"
        try {
            // Persist the canonical JSONL event first; TXT is a rebuildable mirror.
            FileOutputStream(jsonFile, true).use { stream ->
                stream.write(jsonRecord.toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
            FileOutputStream(file, true).use { stream ->
                stream.write(record.toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
        } catch (error: Exception) {
            android.util.Log.e("VIRUS-JOURNAL", "Не удалось сохранить событие журнала", error)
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
            appendEvent("APP_RECOVERED_AFTER_UNFINISHED_RUN", "unknown", "Предыдущий процесс завершился до записи результата.")
        }
    }

    @Synchronized
    fun read(): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""

    /** Creates a self-contained ZIP bundle for sharing or attaching to a support request. */
    @Synchronized
    fun createZipArchive(): ByteArray {
        val now = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val appVersion = packageInfo.versionName ?: "unknown"
        val appVersionCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
        val device = JSONObject()
            .put("manufacturer", Build.MANUFACTURER)
            .put("brand", Build.BRAND)
            .put("model", Build.MODEL)
            .put("device", Build.DEVICE)
            .put("product", Build.PRODUCT)
            .put("android_version", Build.VERSION.RELEASE)
            .put("sdk_int", Build.VERSION.SDK_INT)
            .put("supported_abis", org.json.JSONArray(Build.SUPPORTED_ABIS.toList()))
        val app = JSONObject()
            .put("package", context.packageName)
            .put("version_name", appVersion)
            .put("version_code", appVersionCode)
        val manifest = JSONObject()
            .put("archive_format", "VIRUS_DIAGNOSTICS_ZIP")
            .put("schema_version", 1)
            .put("created_at", now)
            .put("device", device)
            .put("app", app)
            .put("privacy", "Prompts and generated assistant responses are not included.")
        val report = buildString {
            appendLine("VIRUS DIAGNOSTICS REPORT")
            appendLine("Created: $now")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Package: ${context.packageName}")
            appendLine("App version: $appVersion ($appVersionCode)")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine()
            appendLine("The detailed event history is stored in inference-journal.txt and inference-journal.jsonl.")
            appendLine("Prompts and generated responses are intentionally excluded.")
        }
        val journalText = read()
        val journalJsonl = if (jsonFile.exists()) jsonFile.readText(Charsets.UTF_8) else ""
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun add(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add("report.txt", report)
            add("manifest.json", manifest.toString(2))
            add("inference-journal.txt", journalText)
            add("inference-journal.jsonl", journalJsonl)
            add("README.txt", "VIRUS diagnostics bundle. Attach this ZIP to the support conversation. Do not edit the files before sharing.\n")
        }
        return output.toByteArray()
    }

    @Synchronized
    fun clear() {
        if (file.exists()) file.delete()
        if (jsonFile.exists()) jsonFile.delete()
    }
}
