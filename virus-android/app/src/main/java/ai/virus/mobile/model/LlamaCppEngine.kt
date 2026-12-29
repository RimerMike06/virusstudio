package ai.virus.mobile.model

/**
 * JNI bridge to the upstream llama.cpp runtime.
 *
 * Model loading/generation are blocking native calls. Invoke them from Dispatchers.IO
 * and keep generation off the Android main thread.
 */
class LlamaCppEngine {
    companion object {
        init {
            System.loadLibrary("virus_inference")
        }
    }

    external fun nativeVersion(): String
    external fun nativeGenerate(modelPath: String, prompt: String, maxTokens: Int = 256): String

    fun version(): String = nativeVersion()

    fun generate(model: LocalModelInfo, prompt: String, maxTokens: Int = 256): String {
        require(model.file.isFile && model.file.extension.equals("gguf", ignoreCase = true)) {
            "GGUF-модель не найдена."
        }
        require(prompt.isNotBlank()) { "Введите сообщение." }
        return nativeGenerate(model.file.absolutePath, prompt, maxTokens.coerceIn(1, 1024))
    }
}
