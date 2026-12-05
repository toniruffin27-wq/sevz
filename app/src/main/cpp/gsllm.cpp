// Source AI Sevz (same bridge as Great Source AI) - thin JNI bridge to llama.cpp (our own code, not copied from any app).
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>
#include "llama.h"

#define TAG "gsllm"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic<bool> cancel{false};
};

static void log_cb(ggml_log_level level, const char * text, void *) {
    if (level >= GGML_LOG_LEVEL_ERROR) __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", text);
}

// length of the longest prefix of s made of complete UTF-8 sequences
static size_t utf8_complete(const std::string & s) {
    size_t n = s.size(), i = n;
    int back = 0;
    while (i > 0 && back < 4) {
        unsigned char c = (unsigned char) s[i - 1];
        if ((c & 0xC0) == 0x80) { i--; back++; continue; }
        int need = (c & 0x80) == 0 ? 1 : (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : (c & 0xF8) == 0xF0 ? 4 : 1;
        return (back + 1 >= need) ? n : i - 1;
    }
    return n;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_sourceai_sevz_LocalLlm_nLoad(JNIEnv * env, jclass, jstring jpath, jint nCtx, jint nThreads) {
    static bool inited = false;
    if (!inited) { llama_log_set(log_cb, nullptr); llama_backend_init(); inited = true; }
    const char * path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = nThreads;
    cp.n_threads_batch = nThreads;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); return 0; }
    Engine * e = new Engine();
    e->model = model; e->ctx = ctx; e->vocab = llama_model_get_vocab(model);
    return (jlong) e;
}

extern "C" JNIEXPORT void JNICALL
Java_com_sourceai_sevz_LocalLlm_nCancel(JNIEnv *, jclass, jlong h) {
    if (h) ((Engine *) h)->cancel = true;
}

extern "C" JNIEXPORT void JNICALL
Java_com_sourceai_sevz_LocalLlm_nFree(JNIEnv *, jclass, jlong h) {
    Engine * e = (Engine *) h;
    if (!e) return;
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);
    delete e;
}

// Generates a reply for an already formatted prompt. Calls cb.onPiece(byte[]) with UTF-8 text pieces;
// returns 0 = finished, 1 = cancelled, 2 = hit maxTokens, negative = error.
extern "C" JNIEXPORT jint JNICALL
Java_com_sourceai_sevz_LocalLlm_nGenerate(JNIEnv * env, jclass, jlong h, jstring jprompt, jint maxTokens,
                                            jfloat temp, jobject cb) {
    Engine * e = (Engine *) h;
    if (!e) return -1;
    e->cancel = false;
    jclass cbc = env->GetObjectClass(cb);
    jmethodID onPiece = env->GetMethodID(cbc, "onPiece", "([B)V");

    const char * p = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(p);
    env->ReleaseStringUTFChars(jprompt, p);

    int n = -llama_tokenize(e->vocab, prompt.c_str(), (int) prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> toks(n);
    if (llama_tokenize(e->vocab, prompt.c_str(), (int) prompt.size(), toks.data(), n, true, true) < 0) return -2;
    const int nCtx = (int) llama_n_ctx(e->ctx);
    if (n + 8 >= nCtx) return -3;

    llama_memory_clear(llama_get_memory(e->ctx), true);
    llama_batch_ext * batch = llama_batch_ext_init(e->ctx);
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(e->vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    int rc = 0;
    // prompt in chunks of 512
    llama_pos pos = 0;
    for (int i = 0; i < n && rc == 0; i += 512) {
        int m = std::min(512, n - i);
        llama_batch_ext_clear(batch);
        for (int k = 0; k < m; k++) {
            int idx = llama_batch_ext_add_token(batch, 0, toks[i + k]);
            llama_pos ps = pos + k;
            llama_batch_ext_set_pos(batch, idx, &ps);
        }
        if (i + m == n) llama_batch_ext_set_output_logits(batch, m - 1, true);
        if (llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) rc = -4;
        pos += m;
        if (e->cancel) rc = 1;
    }
    std::string pending;
    int produced = 0;
    while (rc == 0) {
        llama_token t = llama_sampler_sample(smpl, e->ctx, -1);
        if (llama_vocab_is_eog(e->vocab, t)) break;
        char buf[256];
        int len = llama_token_to_piece(e->vocab, t, buf, sizeof(buf), 0, false);
        if (len > 0) pending.append(buf, len);
        size_t ok = utf8_complete(pending);
        if (ok > 0) {
            jbyteArray arr = env->NewByteArray((jsize) ok);
            env->SetByteArrayRegion(arr, 0, (jsize) ok, (const jbyte *) pending.data());
            env->CallVoidMethod(cb, onPiece, arr);
            env->DeleteLocalRef(arr);
            if (env->ExceptionCheck()) { env->ExceptionClear(); rc = -5; break; }
            pending.erase(0, ok);
        }
        if (e->cancel) { rc = 1; break; }
        if (++produced >= maxTokens) { rc = 2; break; }
        if (pos + 1 >= nCtx) { rc = 2; break; }
        llama_batch_ext_clear(batch);
        int idx = llama_batch_ext_add_token(batch, 0, t);
        llama_batch_ext_set_pos(batch, idx, &pos);
        llama_batch_ext_set_output_logits(batch, idx, true);
        pos++;
        if (llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) { rc = -4; break; }
    }
    llama_sampler_free(smpl);
    llama_batch_ext_free(batch);
    return rc;
}
