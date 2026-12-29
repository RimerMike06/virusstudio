package ai.virus.mobile.model

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Append-only, on-device performance journal. It stores metrics, not prompts or answers. */
class InferenceJournal(context: Context) {
    private val file = File(context.filesDir, "inference-journal.txt")

    @Synchronized
    fun append(modelName: String, result: String, status: String) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val safeModel = modelName.replace('\n', ' ').replace('\r', ' ')
        val safeResult = result.replace('\n', ' ').replace('\r', ' ')
        val safeStatus = status.replace('\n', ' ').replace('\r', ' ')
        file.appendText(
            "[$timestamp]\nМодель: $safeModel\nРезультат: $safeResult\nДиагностика: $safeStatus\n---\n",
            Charsets.UTF_8
        )
    }

    @Synchronized
    fun read(): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""

    @Synchronized
    fun clear() {
        if (file.exists()) file.delete()
    }
}
