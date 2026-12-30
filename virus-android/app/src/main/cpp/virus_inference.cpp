#include <jni.h>
#include <android/log.h>
#include <string>
#include <mutex>
#include <atomic>
#include <cstdio>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "VIRUS-LLAMA", __VA_ARGS__)
static constexpr int32_t VIRUS_EXPERIMENTAL_GPU_LAYERS = 8;
static std::mutex engine_mutex;
static llama_model *loaded_model = nullptr;
static std::string loaded_model_path;
static std::atomic<bool> cancel_requested(false);
static std::mutex status_mutex;
static std::string inference_status = "Ожидание запроса";

static void set_status(const char *value) {
    std::lock_guard<std::mutex> lock(status_mutex);
    inference_status = value;
}
static void throw_java(JNIEnv *env, const char *message) {
    jclass exception_class = env->FindClass("java/lang/IllegalStateException");
    if (exception_class != nullptr) env->ThrowNew(exception_class, message);
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeStatus(JNIEnv *env, jobject) {
    std::lock_guard<std::mutex> lock(status_mutex);
    return env->NewStringUTF(inference_status.c_str());
}
extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeVersion(JNIEnv *env, jobject) {
    const char *version = llama_version();
    const std::string info = std::string("VIRUS_EXPERIMENTAL_OPENCL_8LAYERS; llama.cpp=") + (version ? version : "unknown");
    return env->NewStringUTF(info.c_str());
}
extern "C" JNIEXPORT jboolean JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeLoad(JNIEnv *env, jobject, jstring model_path) {
    if (!model_path) { throw_java(env, "Путь к GGUF-модели не задан."); return JNI_FALSE; }
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (!path) return JNI_FALSE;
    const std::string requested(path);
    env->ReleaseStringUTFChars(model_path, path);
    std::lock_guard<std::mutex> lock(engine_mutex);
    if (loaded_model && loaded_model_path == requested) return JNI_TRUE;
    if (loaded_model) { llama_model_free(loaded_model); loaded_model = nullptr; loaded_model_path.clear(); }
    cancel_requested.store(false);
    llama_model_params params = llama_model_default_params();
    params.n_gpu_layers = VIRUS_EXPERIMENTAL_GPU_LAYERS;
    LOGE("Experimental OpenCL backend requested: gpu_layers=%d", VIRUS_EXPERIMENTAL_GPU_LAYERS);
    LOGE("llama.cpp system: %s", llama_print_system_info());
    loaded_model = llama_model_load_from_file(requested.c_str(), params);
    if (!loaded_model) {
        LOGE("Experimental model load failed; OpenCL device/driver may be unavailable.");
        throw_java(env, "Не удалось загрузить модель в экспериментальном OpenCL-режиме. Проверь драйвер Adreno и память.");
        return JNI_FALSE;
    }
    loaded_model_path = requested;
    return JNI_TRUE;
}
extern "C" JNIEXPORT void JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeCancel(JNIEnv *env, jobject, jstring source) {
    std::string origin = "UNKNOWN";
    if (source) {
        const char *value = env->GetStringUTFChars(source, nullptr);
        if (value) { origin = value; env->ReleaseStringUTFChars(source, value); }
    }
    cancel_requested.store(true);
    const std::string status = "Получена команда остановки · источник=" + origin;
    set_status(status.c_str());
    LOGE("Cancellation requested: source=%s", origin.c_str());
}
extern "C" JNIEXPORT void JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeUnload(JNIEnv *, jobject) {
    cancel_requested.store(true);
    set_status("Выгрузка экспериментальной модели");
    std::lock_guard<std::mutex> lock(engine_mutex);
    if (loaded_model) { llama_model_free(loaded_model); loaded_model = nullptr; loaded_model_path.clear(); }
}
extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeGenerate(JNIEnv *env, jobject, jstring model_path, jstring prompt, jint max_tokens) {
    if (!model_path || !prompt || max_tokens <= 0) { throw_java(env, "Некорректные параметры генерации VIRUS."); return nullptr; }
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (!path) return nullptr;
    const std::string requested(path);
    env->ReleaseStringUTFChars(model_path, path);
    const char *input = env->GetStringUTFChars(prompt, nullptr);
    if (!input) return nullptr;
    const std::string prompt_text(input);
    env->ReleaseStringUTFChars(prompt, input);
    if (prompt_text.empty()) { throw_java(env, "Пустой запрос модели."); return nullptr; }

    std::lock_guard<std::mutex> lock(engine_mutex);
    if (!loaded_model || loaded_model_path != requested) { throw_java(env, "Экспериментальная модель не загружена."); return nullptr; }
    cancel_requested.store(false);
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 2048;
    cp.n_batch = 128;
    cp.n_ubatch = 64;
    cp.n_threads = 4;
    cp.n_threads_batch = 4;
    LOGE("Experimental config: n_ctx=%u n_batch=%u n_ubatch=%u n_threads=%d n_threads_batch=%d gpu_layers=%d",
         cp.n_ctx, cp.n_batch, cp.n_ubatch, cp.n_threads, cp.n_threads_batch, VIRUS_EXPERIMENTAL_GPU_LAYERS);
    llama_context *ctx = llama_init_from_model(loaded_model, cp);
    if (!ctx) { throw_java(env, "Не удалось создать экспериментальный контекст."); return nullptr; }

    const llama_vocab *vocab = llama_model_get_vocab(loaded_model);
    const int needed = -llama_tokenize(vocab, prompt_text.c_str(), (int)prompt_text.size(), nullptr, 0, true, true);
    if (needed <= 0 || needed > (int)cp.n_ctx) { llama_free(ctx); throw_java(env, "Некорректный размер prompt."); return nullptr; }
    std::vector<llama_token> tokens((size_t)needed);
    const int count = llama_tokenize(vocab, prompt_text.c_str(), (int)prompt_text.size(), tokens.data(), (int)tokens.size(), true, true);
    if (count <= 0 || count > (int)cp.n_ctx) { llama_free(ctx); throw_java(env, "Не удалось токенизировать prompt."); return nullptr; }
    tokens.resize((size_t)count);

    constexpr int32_t CHUNK = 64;
    llama_batch batch = llama_batch_init(CHUNK, 0, 1);
    if (!batch.token || !batch.pos || !batch.n_seq_id || !batch.seq_id || !batch.logits) {
        llama_batch_free(batch); llama_free(ctx); throw_java(env, "Не удалось выделить batch."); return nullptr;
    }
    bool failed = false;
    for (int32_t offset = 0; offset < count; offset += CHUNK) {
        if (cancel_requested.load()) { failed = true; break; }
        const int32_t n = std::min(CHUNK, count - offset);
        batch.n_tokens = n;
        for (int32_t i = 0; i < n; ++i) {
            const int32_t pos = offset + i;
            batch.token[i] = tokens[(size_t)pos]; batch.pos[i] = pos;
            batch.n_seq_id[i] = 1; batch.seq_id[i][0] = 0;
            batch.logits[i] = (pos == count - 1) ? 1 : 0;
        }
        const auto started = std::chrono::steady_clock::now();
        const int rc = llama_decode(ctx, batch);
        const double seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - started).count();
        LOGE("OpenCL prefill block offset=%d count=%d rc=%d seconds=%.3f", offset, n, rc, seconds);
        if (rc != 0) { failed = true; break; }
    }
    llama_batch_free(batch);
    if (failed) { llama_free(ctx); throw_java(env, "Экспериментальный prefill остановлен или завершился ошибкой."); return nullptr; }

    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!sampler) { llama_free(ctx); throw_java(env, "Не удалось создать sampler."); return nullptr; }
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    std::string output;
    const auto gen_started = std::chrono::steady_clock::now();
    int generated = 0;
    bool decode_failed = false;
    for (int i = 0; i < max_tokens && !cancel_requested.load(); ++i) {
        const llama_token token = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        char piece[512];
        const int bytes = llama_token_to_piece(vocab, token, piece, (int)sizeof(piece), 0, true);
        if (bytes < 0) {
            std::vector<char> larger((size_t)-bytes);
            const int actual = llama_token_to_piece(vocab, token, larger.data(), (int32_t)larger.size(), 0, true);
            if (actual > 0) output.append(larger.data(), (size_t)actual);
        } else if (bytes > 0) output.append(piece, (size_t)bytes);
        llama_sampler_accept(sampler, token);
        ++generated;
        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(ctx, next) != 0) { decode_failed = true; break; }
    }
    const double gen_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - gen_started).count();
    LOGE("Experimental generation finished: tokens=%d seconds=%.3f tok_s=%.3f cancelled=%d failed=%d",
         generated, gen_seconds, gen_seconds > 0 ? generated / gen_seconds : 0.0, cancel_requested.load() ? 1 : 0, decode_failed ? 1 : 0);
    llama_sampler_free(sampler);
    llama_free(ctx);
    if (decode_failed || cancel_requested.load()) { throw_java(env, "Экспериментальная генерация остановлена или завершилась ошибкой."); return nullptr; }
    if (output.empty()) { throw_java(env, "Модель не выдала текст."); return nullptr; }
    return env->NewStringUTF(output.c_str());
}
