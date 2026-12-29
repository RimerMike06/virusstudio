package ai.virus.mobile.model

import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class LocalModelInfo(
    val file: File,
    val sizeBytes: Long,
    val sha256: String
) {
    val displayName: String get() = file.name
}

class LocalModelStore(context: Context) {
    private val appContext = context.applicationContext
    private val modelsDir = File(appContext.filesDir, "models").apply { mkdirs() }

    fun list(): List<LocalModelInfo> = modelsDir.listFiles()
        ?.filter { it.isFile && it.extension.equals("gguf", ignoreCase = true) }
        ?.map { file ->
            LocalModelInfo(file, file.length(), File(file.parentFile, file.name + ".sha256").takeIf { it.isFile }?.readText()?.trim().orEmpty())
        }
        ?.sortedBy { it.displayName }
        .orEmpty()

    fun import(uri: Uri): LocalModelInfo {
        val resolver = appContext.contentResolver
        val displayName = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "model.gguf"
        require(displayName.endsWith(".gguf", ignoreCase = true)) {
            "Выберите файл модели в формате GGUF."
        }

        val destination = File(modelsDir, "${UUID.randomUUID()}-${displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
        val available = StatFs(modelsDir.absolutePath).availableBytes
        resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            val expected = descriptor.length
            require(expected <= 0L || expected + 128L * 1024 * 1024 < available) {
                "Недостаточно свободного места для копирования модели."
            }
        }

        try {
            resolver.openInputStream(uri)?.use { input ->
                destination.outputStream().buffered().use { output -> input.copyTo(output) }
            } ?: error("Не удалось открыть выбранный файл.")
            require(destination.length() > 0L) { "Файл модели пуст." }
            val digest = sha256(destination)\n            File(modelsDir, destination.name + ".sha256").writeText(digest)\n            return LocalModelInfo(destination, destination.length(), digest)
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    fun delete(model: LocalModelInfo): Boolean {
        require(model.file.parentFile?.canonicalFile == modelsDir.canonicalFile) {
            "Недопустимый путь к файлу модели."
        }
        val sidecar = File(modelsDir, model.file.name + ".sha256")\n        sidecar.delete()\n        return model.file.delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
