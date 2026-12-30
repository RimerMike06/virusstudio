package ai.virus.mobile.model

/**
 * JNI bridge to llama.cpp. Native model memory is retained until unload().
 * All load/generate/unload calls must be made off the Android main thread.
 */
class LlamaCppEngine {
    companion object {
        init {
            System.loadLibrary("virus_inference")
        }
    }

    external fun nativeVersion(): String
    private external fun nativeStatus(): String
    private external fun nativeLoad(modelPath: String): Boolean
    private external fun nativeGenerate(modelPath: String, prompt: String, maxTokens: Int): String
    private external fun nativeCancel(source: String)
    private external fun nativeUnload()

    @Volatile
    private var loadedPath: String? = null

    fun version(): String = nativeVersion()
    fun status(): String = nativeStatus()

    @Synchronized
    fun load(model: LocalModelInfo) {
        require(model.file.isFile && model.file.extension.equals("gguf", ignoreCase = true)) {
            "GGUF-модель не найдена."
        }
        val path = model.file.absolutePath
        if (loadedPath == path) return
        check(nativeLoad(path)) { "Не удалось загрузить локальную модель." }
        loadedPath = path
    }

    fun generate(model: LocalModelInfo, prompt: String, maxTokens: Int = 384): String {
        require(prompt.isNotBlank()) { "Введите сообщение." }
        val path = model.file.absolutePath
        check(loadedPath == path) { "Модель ещё не загружена." }
        return nativeGenerate(path, prompt, maxTokens.coerceIn(1, 1024))
    }

    /** Requests cooperative cancellation; safe to call while JNI generation is running. */
    fun cancel(source: String = "UNSPECIFIED") {
        nativeCancel(source)
    }

    @Synchronized
    fun unload() {
        nativeCancel("MODEL_UNLOAD")
        nativeUnload()
        loadedPath = null
    }
}
