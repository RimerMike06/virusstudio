#include <jni.h>
#include <android/log.h>
#include <string>
#include <cstring>
#include <vector>
#include <mutex>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "VIRUS-LLAMA", __VA_ARGS__)

static std::mutex engine_mutex;

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeVersion(JNIEnv *env, jobject) {
    return env->NewStringUTF(llama_version());
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_virus_mobile_model_LlamaCppEngine_nativeGenerate(
        JNIEnv *env, jobject, jstring model_path, jstring prompt, jint max_tokens) {
    std::lock_guard<std::mutex> lock(engine_mutex);
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    const char *input = env->GetStringUTFChars(prompt, nullptr);
    std::string output;

    llama_model_params model_params = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(model_path, path);
    if (!model) {
        env->ReleaseStringUTFChars(prompt, input);
        return env->NewStringUTF("Не удалось загрузить GGUF-модель.");
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048;
    ctx_params.n_batch = 512;
    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (!ctx) {
        llama_model_free(model);
        env->ReleaseStringUTFChars(prompt, input);
        return env->NewStringUTF("Не удалось создать контекст модели.");
    }

    const llama_vocab * vocab = llama_model_get_vocab(model);
    const int needed = -llama_tokenize(vocab, input, (int) strlen(input), nullptr, 0, true, true);
    std::vector<llama_token> tokens(needed);
    const int token_count = llama_tokenize(vocab, input, (int) strlen(input),
        tokens.data(), (int) tokens.size(), true, true);
    env->ReleaseStringUTFChars(prompt, input);

    if (token_count < 0) {
        output = "Не удалось токенизировать запрос.";
    } else {
        tokens.resize(token_count);
        llama_batch batch = llama_batch_get_one(tokens.data(), (int) tokens.size());
        if (llama_decode(ctx, batch) != 0) {
            output = "Ошибка обработки входного текста.";
        } else {
            llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
            llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
            for (int i = 0; i < max_tokens; ++i) {
                const llama_token token = llama_sampler_sample(sampler, ctx, -1);
                if (llama_vocab_is_eog(vocab, token)) break;
                char piece[256];
                const int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
                if (n > 0) output.append(piece, n);
                llama_sampler_accept(sampler, token);
                llama_batch next = llama_batch_get_one(&token, 1);
                if (llama_decode(ctx, next) != 0) break;
            }
            llama_sampler_free(sampler);
        }
    }

    llama_free(ctx);
    llama_model_free(model);
    return env->NewStringUTF(output.c_str());
}
