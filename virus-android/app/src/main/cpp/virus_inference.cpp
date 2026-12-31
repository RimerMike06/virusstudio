#include <jni.h>
#include <android/log.h>
#include <string>
#include <cstring>
#include <cstdio>
#include <algorithm>
#include <vector>
#include <mutex>
#include <atomic>
#include <chrono>
#include <thread>
#include <condition_variable>
#include <string>
#include "llama.h"
#include "ggml-backend.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "VIRUS-LLAMA", __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "VIRUS-LLAMA", __VA_ARGS__)

static std::mutex engine_mutex;
static llama_model *loaded_model = nullptr;
static std::string loaded_model_path;
static std::atomic<bool> cancel_requested(false);
static std::mutex status_mutex;
static std::string inference_status = "Ожидание запроса";
static std::string gpu_diagnostics = "GPU_DIAGNOSTICS=NOT_CHECKED";
static std::string gpu_offload_report = "GPU_OFFLOAD=NOT_CONFIRMED";
static constexpr int32_t VIRUS_EXPERIMENTAL_GPU_LAYERS = 8;

static void set_status(const char *value) {
    std::lock_guard<std::mutex> lock(status_mutex);
    inference_status = value;
}

static void append_gpu_diagnostic(const std::string &value) {
    std::lock_guard<std::mutex> lock(status_mutex);
    gpu_diagnostics = value;
}

static void virus_llama_log(enum ggml_log_level level, const char * text, void *) {
    if (text == nullptr) return;
    if (level >= GGML_LOG_LEVEL_WARN) {
        __android_log_print(ANDROID_LOG_WARN, "VIRUS-LLAMA", "%s", text);
    } else if (level == GGML_LOG_LEVEL_INFO) {
        __android_log_print(ANDROID_LOG_INFO, "VIRUS-LLAMA", "%s", text);
    }
    std::string line(text);
    if (line.find("offload") != std::string::npos ||
        line.find("OpenCL") != std::string::npos ||
        line.find("opencl") != std::string::npos ||
        line.find("GPU") != std::string::npos ||
        line.find("Vulkan") != std::string::npos ||
        line.find("vulkan") != std::string::npos) {
        std::lock_guard<std::mutex> lock(status_mutex);
        if (line.find("offload") != std::string::npos || line.find("offloaded") != std::string::npos) {
            gpu_offload_report = "GPU_OFFLOAD_LOG=" + line;
        }
        gpu_diagnostics = "GPU_RUNTIME_LOG=" + line;
    }
}

static std::string inspect_backend_devices() {
    std::string report = "GPU_BACKENDS";
    const size_t count = ggml_backend_dev_count();
    bool gpu_found = false;
    for (size_t i = 0; i < count; ++i) {
        ggml_backend_dev_t device = ggml_backend_dev_get(i);
        if (device == nullptr) continue;
        const char *name = ggml_backend_dev_name(device);
        const char *description = ggml_backend_dev_description(device);
        const auto type = ggml_backend_dev_type(device);
        const char *type_name = type == GGML_BACKEND_DEVICE_TYPE_GPU ? "GPU" :
            type == GGML_BACKEND_DEVICE_TYPE_IGPU ? "IGPU" :
            type == GGML_BACKEND_DEVICE_TYPE_CPU ? "CPU" : "OTHER";
        size_t free_bytes = 0, total_bytes = 0;
        ggml_backend_dev_memory(device, &free_bytes, &total_bytes);
        char entry[512];
        std::snprintf(entry, sizeof(entry), " | %s:%s (%s) memory=%zu/%zu",
                      type_name, name ? name : "unknown",
                      description ? description : "no-description",
                      free_bytes, total_bytes);
        report += entry;
        if (type == GGML_BACKEND_DEVICE_TYPE_GPU || type == GGML_BACKEND_DEVICE_TYPE_IGPU) {
            gpu_found = true;
        }
    }
    report += gpu_found ? " | GPU_DEVICE_DETECTED" : " | NO_GPU_DEVICE_REGISTERED";
    return report;
}

static void throw_java(JNIEnv *env, const char *message) {
    jclass exception_class = env->FindClass("java/lang/IllegalStateException");
    if (exception_class != nullptr) env->ThrowNew(exception_class, message);
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeStatus(JNIEnv *env, jobject) {
    std::lock_guard<std::mutex> lock(status_mutex);
    const std::string combined = inference_status + " · " + gpu_diagnostics + " · " + gpu_offload_report;
    return env->NewStringUTF(combined.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeVersion(JNIEnv *env, jobject) {
    const char *version = llama_version();
    if (version == nullptr) return nullptr;
    const std::string build_info = std::string("VIRUS_NATIVE_BUILD=experimental-opencl-vulkan-8layers; llama.cpp=") + version;
    return env->NewStringUTF(build_info.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeLoad(JNIEnv *env, jobject, jstring model_path) {
    if (model_path == nullptr) {
        throw_java(env, "Путь к GGUF-модели не задан.");
        return JNI_FALSE;
    }
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(engine_mutex);
    const std::string requested(path);
    env->ReleaseStringUTFChars(model_path, path);
    if (loaded_model != nullptr && loaded_model_path == requested) return JNI_TRUE;

    if (loaded_model != nullptr) {
        llama_model_free(loaded_model);
        loaded_model = nullptr;
        loaded_model_path.clear();
    }
    cancel_requested.store(false);
    llama_log_set(virus_llama_log, nullptr);
    llama_backend_init();
    const std::string backend_report = inspect_backend_devices();
    append_gpu_diagnostic(backend_report);
    LOGE("%s", backend_report.c_str());
    llama_model_params params = llama_model_default_params();
    // Experimental OpenCL mode: offload the benchmark-selected eight layers to Adreno.
    params.n_gpu_layers = VIRUS_EXPERIMENTAL_GPU_LAYERS;
    LOGE("llama.cpp system: %s", llama_print_system_info());
    LOGE("Experimental OpenCL + Vulkan inference requested; GPU layers: %d", params.n_gpu_layers);
    loaded_model = llama_model_load_from_file(requested.c_str(), params);
    if (loaded_model == nullptr) {
        LOGE("Failed to load model: %s", requested.c_str());
        throw_java(env, "Не удалось загрузить GGUF-модель. Проверь файл и свободную память.");
        return JNI_FALSE;
    }
    loaded_model_path = requested;
    const int32_t model_layers = llama_model_n_layer(loaded_model);
    char load_report[256];
    std::snprintf(load_report, sizeof(load_report),
                  "MODEL_LOAD_SUCCESS requested_gpu_layers=%d model_layers=%d; actual offload requires backend load log confirmation",
                  VIRUS_EXPERIMENTAL_GPU_LAYERS, model_layers);
    LOGE("%s", load_report);
    set_status(load_report);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeCancel(JNIEnv *env, jobject, jstring source) {
    std::string origin = "UNKNOWN";
    if (source != nullptr) {
        const char *value = env->GetStringUTFChars(source, nullptr);
        if (value != nullptr) {
            origin = value;
            env->ReleaseStringUTFChars(source, value);
        }
    }
    cancel_requested.store(true);
    const std::string status = "Получена команда остановки · источник=" + origin;
    set_status(status.c_str());
    LOGE("Cancellation requested: source=%s", origin.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeUnload(JNIEnv *, jobject) {
    cancel_requested.store(true);
    set_status("Выгрузка модели: nativeUnload");
    LOGE("Native model unload requested");
    std::lock_guard<std::mutex> lock(engine_mutex);
    if (loaded_model != nullptr) {
        llama_model_free(loaded_model);
        loaded_model = nullptr;
        loaded_model_path.clear();
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeGenerate(
        JNIEnv *env, jobject, jstring model_path, jstring prompt, jint max_tokens) {
    if (model_path == nullptr || prompt == nullptr || max_tokens <= 0) {
        throw_java(env, "Некорректные параметры генерации VIRUS.");
        return nullptr;
    }

    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) return nullptr;
    const std::string requested_path(path);
    env->ReleaseStringUTFChars(model_path, path);

    const char *input = env->GetStringUTFChars(prompt, nullptr);
    if (input == nullptr) return nullptr;
    const std::string prompt_text(input);
    env->ReleaseStringUTFChars(prompt, input);
    if (prompt_text.empty()) {
        throw_java(env, "Пустой запрос модели.");
        return nullptr;
    }

    LOGE("Generation requested: prompt_chars=%zu max_tokens=%d", prompt_text.size(), max_tokens);
    set_status("Запрос принят; native=experimental-opencl-8layers; ожидание движка");
    std::lock_guard<std::mutex> lock(engine_mutex);
    set_status("Проверка загруженной модели");
    if (loaded_model == nullptr || loaded_model_path != requested_path) {
        throw_java(env, "Модель не загружена или была заменена. Подключи её заново.");
        return nullptr;
    }
    cancel_requested.store(false);
    set_status("Создание контекста модели");

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048;
    // Match the Termux benchmark's CPU thread count; GPU offload remains limited to 8 layers.
    // No CPU affinity is forced; Android retains control of scheduling.
    ctx_params.n_batch = 128;
    ctx_params.n_ubatch = 64;
    ctx_params.n_threads = 4;
    ctx_params.n_threads_batch = 2;
    LOGE("VIRUS native config: build=experimental-opencl-8layers n_ctx=%u n_batch=%u n_ubatch=%u n_threads=%d n_threads_batch=%d prefill_chunk=64 gpu_layers=%d",
         ctx_params.n_ctx, ctx_params.n_batch, ctx_params.n_ubatch,
         ctx_params.n_threads, ctx_params.n_threads_batch, VIRUS_EXPERIMENTAL_GPU_LAYERS);
    LOGE("llama.cpp CPU backend/system info: %s", llama_print_system_info());
    const auto context_started = std::chrono::steady_clock::now();
    llama_context *ctx = llama_init_from_model(loaded_model, ctx_params);
    const double context_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - context_started).count();
    char context_status[128];
    std::snprintf(context_status, sizeof(context_status), "Контекст создан за %.2f сек", context_seconds);
    set_status(context_status);
    LOGE("%s", context_status);
    if (ctx == nullptr) {
        throw_java(env, "Не удалось создать контекст. Возможно, недостаточно оперативной памяти.");
        return nullptr;
    }

    set_status("Токенизация запроса");
    const auto tokenization_started = std::chrono::steady_clock::now();
    const llama_vocab *vocab = llama_model_get_vocab(loaded_model);
    const int needed = -llama_tokenize(vocab, prompt_text.c_str(),
        static_cast<int>(prompt_text.size()), nullptr, 0, true, true);
    if (needed <= 0) {
        llama_free(ctx);
        throw_java(env, "Не удалось токенизировать запрос.");
        return nullptr;
    }

    std::vector<llama_token> tokens(static_cast<size_t>(needed));
    const int token_count = llama_tokenize(vocab, prompt_text.c_str(),
        static_cast<int>(prompt_text.size()), tokens.data(),
        static_cast<int>(tokens.size()), true, true);
    if (token_count <= 0 || token_count > static_cast<int>(ctx_params.n_ctx)) {
        llama_free(ctx);
        throw_java(env, "Запрос превышает размер контекста или не может быть токенизирован.");
        return nullptr;
    }
    tokens.resize(static_cast<size_t>(token_count));
    const double tokenization_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - tokenization_started).count();
    char tokenization_status[128];
    std::snprintf(tokenization_status, sizeof(tokenization_status), "Токенизация: %d токенов за %.2f сек", token_count, tokenization_seconds);
    set_status(tokenization_status);
    LOGE("%s", tokenization_status);

    if (cancel_requested.load()) {
        llama_free(ctx);
        throw_java(env, "Генерация остановлена до обработки запроса.");
        return nullptr;
    }
    using SteadyClock = std::chrono::steady_clock;
    const auto inference_started = std::chrono::steady_clock::now();
    const auto prefill_started = inference_started;

    // Prefill the prompt in bounded chunks. A single batch containing the
    // entire prompt can stall or exceed practical batch limits on mobile GPUs/CPUs.
    constexpr int32_t PREFILL_CHUNK = 64;
    llama_batch batch = llama_batch_init(PREFILL_CHUNK, 0, 1);
    if (batch.token == nullptr || batch.pos == nullptr || batch.n_seq_id == nullptr ||
        batch.seq_id == nullptr || batch.logits == nullptr) {
        llama_batch_free(batch);
        llama_free(ctx);
        throw_java(env, "Не удалось выделить память для обработки запроса.");
        return nullptr;
    }

    bool prefill_failed = false;
    bool prefill_cancelled = false;
    const int32_t prefill_chunks = (token_count + PREFILL_CHUNK - 1) / PREFILL_CHUNK;
    double previous_chunk_seconds = 0.0;
    for (int32_t offset = 0; offset < token_count; offset += PREFILL_CHUNK) {
        if (cancel_requested.load()) {
            prefill_cancelled = true;
            break;
        }
        const int32_t count = std::min(PREFILL_CHUNK, token_count - offset);
        batch.n_tokens = count;
        for (int32_t i = 0; i < count; ++i) {
            const int32_t token_index = offset + i;
            batch.token[i] = tokens[static_cast<size_t>(token_index)];
            batch.pos[i] = token_index;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (token_index == token_count - 1) ? 1 : 0;
        }

        const int32_t chunk_number = offset / PREFILL_CHUNK + 1;
        char progress[128];
        if (chunk_number == 1) {
            std::snprintf(progress, sizeof(progress),
                          "Prefill chunk=64 · блок %d/%d: токены %d-%d из %d",
                          chunk_number, prefill_chunks, offset + 1, offset + count, token_count);
        } else {
            std::snprintf(progress, sizeof(progress),
                          "Prefill chunk=64 · блок %d/%d: токены %d-%d из %d · прошлый блок %.2f сек",
                          chunk_number, prefill_chunks, offset + 1, offset + count, token_count,
                          previous_chunk_seconds);
        }
        const auto chunk_started = std::chrono::steady_clock::now();
        set_status(progress);
        LOGE("Prompt prefill begin: chunk=%d/%d offset=%d count=%d total=%d",
             chunk_number, prefill_chunks, offset, count, token_count);

        // llama_decode is synchronous and cannot be interrupted safely from another
        // thread. A lightweight watchdog reports liveness without calling llama APIs.
        std::mutex heartbeat_mutex;
        std::condition_variable heartbeat_cv;
        bool decode_finished = false;
        LOGE("Prompt prefill watchdog started: chunk=%d/%d interval=5 sec",
             chunk_number, prefill_chunks);
        std::thread heartbeat_thread([&]() {
            std::unique_lock<std::mutex> heartbeat_lock(heartbeat_mutex);
            while (!heartbeat_cv.wait_for(heartbeat_lock, std::chrono::seconds(5),
                                           [&]() { return decode_finished; })) {
                const double elapsed = std::chrono::duration<double>(
                    std::chrono::steady_clock::now() - chunk_started).count();
                LOGE("Prompt prefill still running: chunk=%d/%d elapsed=%.1f sec",
                     chunk_number, prefill_chunks, elapsed);
            }
            LOGE("Prompt prefill watchdog stopped: chunk=%d/%d",
                 chunk_number, prefill_chunks);
        });

        const int decode_result = llama_decode(ctx, batch);
        {
            std::lock_guard<std::mutex> heartbeat_lock(heartbeat_mutex);
            decode_finished = true;
        }
        heartbeat_cv.notify_one();
        if (heartbeat_thread.joinable()) heartbeat_thread.join();

        previous_chunk_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - chunk_started).count();
        LOGE("Prompt prefill decode returned: chunk=%d/%d result=%d elapsed=%.2f sec",
             chunk_number, prefill_chunks, decode_result, previous_chunk_seconds);
        if (decode_result != 0) {
            LOGE("Prompt prefill failed: chunk=%d/%d result=%d",
                 chunk_number, prefill_chunks, decode_result);
            prefill_failed = true;
            break;
        }
        const double prefill_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - prefill_started).count();
        const double prefill_rate = prefill_seconds > 0.0 ? (offset + count) / prefill_seconds : 0.0;
        char completed[192];
        std::snprintf(completed, sizeof(completed),
                      "Блок %d/%d готов: %d/%d · этот блок %.2f сек · всего %.1f сек · %.1f ток/с",
                      chunk_number, prefill_chunks, offset + count, token_count,
                      previous_chunk_seconds, prefill_seconds, prefill_rate);
        set_status(completed);
        LOGE("Prompt prefill complete: chunk=%d/%d processed=%d/%d",
             chunk_number, prefill_chunks, offset + count, token_count);
    }
    llama_batch_free(batch);

    if (prefill_failed || prefill_cancelled) {
        llama_free(ctx);
        if (prefill_cancelled) {
            set_status("Обработка входа остановлена");
            throw_java(env, "Обработка запроса остановлена.");
        } else {
            set_status("Ошибка обработки входного текста");
            throw_java(env, "Модель не смогла обработать входной текст.");
        }
        return nullptr;
    }

    LOGE("Prompt decode completed: token_count=%d", token_count);
    set_status("Вход обработан; запуск генерации");
    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (sampler == nullptr) {
        llama_free(ctx);
        throw_java(env, "Не удалось создать sampler модели.");
        return nullptr;
    }
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());

    std::string output;
    const auto generation_started = std::chrono::steady_clock::now();
    bool first_token_logged = false;
    double time_to_first_token_seconds = 0.0;
    int generated_tokens = 0;
    bool decode_failed = false;
    bool cancelled = false;
    for (int i = 0; i < max_tokens; ++i) {
        if (cancel_requested.load()) {
            cancelled = true;
            break;
        }
        const llama_token token = llama_sampler_sample(sampler, ctx, -1);
        if (!first_token_logged) {
            time_to_first_token_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - inference_started).count();
            LOGE("First token sampled: time_to_first_token=%.3f sec", time_to_first_token_seconds);
            set_status("Первый токен получен; генерация ответа");
            first_token_logged = true;
        }
        if (llama_vocab_is_eog(vocab, token)) break;

        char piece[512];
        const int piece_size = llama_token_to_piece(vocab, token, piece,
            static_cast<int>(sizeof(piece)), 0, true);
        if (piece_size < 0) {
            std::vector<char> larger(static_cast<size_t>(-piece_size));
            const int actual = llama_token_to_piece(vocab, token, larger.data(),
                static_cast<int32_t>(larger.size()), 0, true);
            if (actual > 0) output.append(larger.data(), static_cast<size_t>(actual));
        } else if (piece_size > 0) {
            output.append(piece, static_cast<size_t>(piece_size));
        }

        llama_sampler_accept(sampler, token);
        ++generated_tokens;
        if (generated_tokens % 8 == 0) {
            const double generation_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - generation_started).count();
            const double generation_rate = generation_seconds > 0.0 ? generated_tokens / generation_seconds : 0.0;
            char generation_progress[160];
            std::snprintf(generation_progress, sizeof(generation_progress),
                          "Генерация: %d токенов · %.1f сек · %.1f ток/с",
                          generated_tokens, generation_seconds, generation_rate);
            set_status(generation_progress);
        }
        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(ctx, next) != 0) {
            decode_failed = true;
            break;
        }
    }

    LOGE("Generation loop finished: output_bytes=%zu cancelled=%d decode_failed=%d",
         output.size(), cancelled ? 1 : 0, decode_failed ? 1 : 0);
    const double prefill_seconds = std::chrono::duration<double>(generation_started - prefill_started).count();
    const double generation_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - generation_started).count();
    const double total_seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - inference_started).count();
    const double prefill_rate = prefill_seconds > 0.0 ? token_count / prefill_seconds : 0.0;
    const double generation_rate = generation_seconds > 0.0 ? generated_tokens / generation_seconds : 0.0;
    char final_status[320];
    std::snprintf(final_status, sizeof(final_status),
                  "%s · TTFT %.2f сек · prefill %.2f сек (%.1f ток/с) · ответ %d токенов за %.2f сек (%.1f ток/с) · всего %.2f сек",
                  cancelled ? "Остановлено" : (decode_failed ? "Ошибка декодирования" : "Готово"),
                  time_to_first_token_seconds, prefill_seconds, prefill_rate,
                  generated_tokens, generation_seconds, generation_rate, total_seconds);
    set_status(final_status);
    llama_sampler_free(sampler);
    llama_free(ctx);
    if (decode_failed) {
        throw_java(env, "Ошибка декодирования во время генерации.");
        return nullptr;
    }
    if (cancelled) {
        throw_java(env, "Генерация остановлена.");
        return nullptr;
    }
    if (output.empty()) {
        throw_java(env, "Модель не выдала текст. Проверь шаблон диалога и параметры генерации.");
        return nullptr;
    }
    return env->NewStringUTF(output.c_str());
}
