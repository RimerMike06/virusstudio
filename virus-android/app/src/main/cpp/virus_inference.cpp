#include <jni.h>
#include <android/log.h>
#include <string>
#include <cstring>
#include <vector>
#include <mutex>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "VIRUS-LLAMA", __VA_ARGS__)

static std::mutex engine_mutex;

static void throw_java(JNIEnv *env, const char *message) {
    jclass exception_class = env->FindClass("java/lang/IllegalStateException");
    if (exception_class != nullptr) {
        env->ThrowNew(exception_class, message);
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeVersion(JNIEnv *env, jobject) {
    const char *version = llama_version();
    if (version == nullptr) {
        throw_java(env, "llama.cpp не вернул версию runtime.");
        return nullptr;
    }
    return env->NewStringUTF(version);
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeGenerate(
        JNIEnv *env, jobject, jstring model_path, jstring prompt, jint max_tokens) {
    if (model_path == nullptr || prompt == nullptr || max_tokens <= 0) {
        throw_java(env, "Некорректные параметры генерации VIRUS.");
        return nullptr;
    }

    std::lock_guard<std::mutex> lock(engine_mutex);
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) return nullptr;

    const char *input = env->GetStringUTFChars(prompt, nullptr);
    if (input == nullptr) {
        env->ReleaseStringUTFChars(model_path, path);
        return nullptr;
    }

    std::string output;
    llama_model_params model_params = llama_model_default_params();
    llama_model *model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(model_path, path);

    if (model == nullptr) {
        env->ReleaseStringUTFChars(prompt, input);
        LOGE("Failed to load model");
        throw_java(env, "Не удалось загрузить GGUF-модель. Проверь файл и свободную память.");
        return nullptr;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048;
    ctx_params.n_batch = 512;
    llama_context *ctx = llama_init_from_model(model, ctx_params);
    if (ctx == nullptr) {
        llama_model_free(model);
        env->ReleaseStringUTFChars(prompt, input);
        LOGE("Failed to create context");
        throw_java(env, "Не удалось создать контекст модели. Возможно, недостаточно оперативной памяти.");
        return nullptr;
    }

    const llama_vocab *vocab = llama_model_get_vocab(model);
    const size_t prompt_length = strlen(input);
    if (prompt_length == 0) {
        env->ReleaseStringUTFChars(prompt, input);
        llama_free(ctx);
        llama_model_free(model);
        throw_java(env, "Пустой запрос модели.");
        return nullptr;
    }

    const int needed = -llama_tokenize(
        vocab, input, static_cast<int>(prompt_length), nullptr, 0, true, true
    );
    if (needed <= 0) {
        env->ReleaseStringUTFChars(prompt, input);
        llama_free(ctx);
        llama_model_free(model);
        throw_java(env, "Не удалось определить размер токенизированного запроса.");
        return nullptr;
    }

    std::vector<llama_token> tokens(static_cast<size_t>(needed));
    const int token_count = llama_tokenize(
        vocab, input, static_cast<int>(prompt_length),
        tokens.data(), static_cast<int>(tokens.size()), true, true
    );
    env->ReleaseStringUTFChars(prompt, input);

    if (token_count <= 0 || token_count > static_cast<int>(ctx_params.n_ctx)) {
        llama_free(ctx);
        llama_model_free(model);
        throw_java(env, token_count > 0
            ? "Запрос превышает размер контекста модели."
            : "Не удалось токенизировать запрос.");
        return nullptr;
    }

    tokens.resize(static_cast<size_t>(token_count));
    llama_batch batch = llama_batch_get_one(tokens.data(), token_count);
    if (llama_decode(ctx, batch) != 0) {
        llama_free(ctx);
        llama_model_free(model);
        LOGE("Prompt decode failed");
        throw_java(env, "Модель не смогла обработать входной текст.");
        return nullptr;
    }

    llama_sampler *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (sampler == nullptr) {
        llama_free(ctx);
        llama_model_free(model);
        throw_java(env, "Не удалось создать sampler модели.");
        return nullptr;
    }
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());

    bool decode_failed = false;
    for (int i = 0; i < max_tokens; ++i) {
        const llama_token token = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;

        char piece[512];
        const int piece_size = llama_token_to_piece(
            vocab, token, piece, static_cast<int>(sizeof(piece)), 0, true
        );
        if (piece_size < 0) {
            char *larger_piece = new char[static_cast<size_t>(-piece_size)];
            const int actual_size = llama_token_to_piece(
                vocab, token, larger_piece, -piece_size, 0, true
            );
            if (actual_size > 0) output.append(larger_piece, actual_size);
            delete[] larger_piece;
        } else if (piece_size > 0) {
            output.append(piece, piece_size);
        }

        llama_sampler_accept(sampler, token);
        llama_batch next = llama_batch_get_one(&token, 1);
        if (llama_decode(ctx, next) != 0) {
            decode_failed = true;
            break;
        }
    }

    llama_sampler_free(sampler);
    llama_free(ctx);
    llama_model_free(model);

    if (decode_failed) {
        LOGE("Generation decode failed");
        throw_java(env, "Ошибка декодирования во время генерации.");
        return nullptr;
    }
    return env->NewStringUTF(output.c_str());
}
