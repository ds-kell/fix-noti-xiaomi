// Wireless debugging pairing crypto: SPAKE2 key exchange, then AES-128-GCM for the peer info.
// Ported from Shizuku (https://github.com/RikkaApps/Shizuku, Apache License 2.0), which follows
// AOSP adb's pairing_auth.cpp. Only the JNI class name and memory handling were changed.
#include <jni.h>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <vector>
#include <android/log.h>
#include <openssl/curve25519.h>
#include <openssl/hkdf.h>
#include <openssl/evp.h>

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "HyperAdbPair", __VA_ARGS__)

static const uint8_t kClientName[] = "adb pair client";
static const uint8_t kServerName[] = "adb pair server";
static constexpr size_t kHkdfKeyLength = 16;

struct PairingContextNative {
    SPAKE2_CTX *spake2_ctx;
    uint8_t msg[SPAKE2_MAX_MSG_SIZE];
    size_t msg_size;
    EVP_AEAD_CTX *aes_ctx;
    uint64_t dec_sequence;
    uint64_t enc_sequence;
};

static jlong Pairing_Constructor(JNIEnv *env, jclass, jbyteArray jPassword) {
    auto spake2_ctx = SPAKE2_CTX_new(spake2_role_alice, kClientName, sizeof(kClientName), kServerName, sizeof(kServerName));
    if (spake2_ctx == nullptr) { LOGE("SPAKE2_CTX_new"); return 0; }
    auto size = env->GetArrayLength(jPassword);
    auto password = env->GetByteArrayElements(jPassword, nullptr);
    auto ctx = (PairingContextNative *) calloc(1, sizeof(PairingContextNative));
    ctx->spake2_ctx = spake2_ctx;
    int status = SPAKE2_generate_msg(spake2_ctx, ctx->msg, &ctx->msg_size, SPAKE2_MAX_MSG_SIZE, (uint8_t *) password, size);
    env->ReleaseByteArrayElements(jPassword, password, JNI_ABORT);
    if (status != 1 || ctx->msg_size == 0) {
        LOGE("SPAKE2_generate_msg");
        SPAKE2_CTX_free(spake2_ctx);
        free(ctx);
        return 0;
    }
    return (jlong) ctx;
}

static jbyteArray Pairing_Msg(JNIEnv *env, jclass, jlong ptr) {
    auto ctx = (PairingContextNative *) ptr;
    jbyteArray out = env->NewByteArray((jsize) ctx->msg_size);
    env->SetByteArrayRegion(out, 0, (jsize) ctx->msg_size, (jbyte *) ctx->msg);
    return out;
}

static jboolean Pairing_InitCipher(JNIEnv *env, jclass, jlong ptr, jbyteArray jTheirMsg) {
    auto ctx = (PairingContextNative *) ptr;
    auto their_size = env->GetArrayLength(jTheirMsg);
    if (their_size > SPAKE2_MAX_MSG_SIZE) return JNI_FALSE;
    auto their_msg = env->GetByteArrayElements(jTheirMsg, nullptr);
    size_t key_material_len = 0;
    uint8_t key_material[SPAKE2_MAX_KEY_SIZE];
    int status = SPAKE2_process_msg(ctx->spake2_ctx, key_material, &key_material_len, sizeof(key_material), (uint8_t *) their_msg, their_size);
    env->ReleaseByteArrayElements(jTheirMsg, their_msg, JNI_ABORT);
    if (status != 1) { LOGE("SPAKE2_process_msg"); return JNI_FALSE; }

    uint8_t key[kHkdfKeyLength];
    static const uint8_t info[] = "adb pairing_auth aes-128-gcm key";
    if (HKDF(key, sizeof(key), EVP_sha256(), key_material, key_material_len, nullptr, 0, info, sizeof(info) - 1) != 1) { LOGE("HKDF"); return JNI_FALSE; }
    ctx->aes_ctx = EVP_AEAD_CTX_new(EVP_aead_aes_128_gcm(), key, sizeof(key), EVP_AEAD_DEFAULT_TAG_LENGTH);
    return ctx->aes_ctx != nullptr ? JNI_TRUE : JNI_FALSE;
}

static jbyteArray Pairing_Crypt(JNIEnv *env, jlong ptr, jbyteArray jIn, bool encrypt) {
    auto ctx = (PairingContextNative *) ptr;
    if (ctx->aes_ctx == nullptr) return nullptr;
    const EVP_AEAD *aead = EVP_AEAD_CTX_aead(ctx->aes_ctx);
    auto in_size = (size_t) env->GetArrayLength(jIn);
    std::vector<uint8_t> in(in_size);
    env->GetByteArrayRegion(jIn, 0, (jsize) in_size, (jbyte *) in.data());
    std::vector<uint8_t> out(in_size + (encrypt ? EVP_AEAD_max_overhead(aead) : 0));
    std::vector<uint8_t> nonce(EVP_AEAD_nonce_length(aead), 0);
    uint64_t &sequence = encrypt ? ctx->enc_sequence : ctx->dec_sequence;
    memcpy(nonce.data(), &sequence, sizeof(sequence));
    size_t written = 0;
    int status = encrypt
            ? EVP_AEAD_CTX_seal(ctx->aes_ctx, out.data(), &written, out.size(), nonce.data(), nonce.size(), in.data(), in.size(), nullptr, 0)
            : EVP_AEAD_CTX_open(ctx->aes_ctx, out.data(), &written, out.size(), nonce.data(), nonce.size(), in.data(), in.size(), nullptr, 0);
    if (!status) { LOGE(encrypt ? "seal" : "open"); return nullptr; }
    ++sequence;
    jbyteArray result = env->NewByteArray((jsize) written);
    env->SetByteArrayRegion(result, 0, (jsize) written, (jbyte *) out.data());
    return result;
}

static jbyteArray Pairing_Encrypt(JNIEnv *env, jclass, jlong ptr, jbyteArray in) { return Pairing_Crypt(env, ptr, in, true); }
static jbyteArray Pairing_Decrypt(JNIEnv *env, jclass, jlong ptr, jbyteArray in) { return Pairing_Crypt(env, ptr, in, false); }

static void Pairing_Destroy(JNIEnv *, jclass, jlong ptr) {
    auto ctx = (PairingContextNative *) ptr;
    if (ctx == nullptr) return;
    SPAKE2_CTX_free(ctx->spake2_ctx);
    if (ctx->aes_ctx) EVP_AEAD_CTX_free(ctx->aes_ctx);
    free(ctx);
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv((void **) &env, JNI_VERSION_1_6) != JNI_OK) return -1;
    JNINativeMethod methods[] = {
            {"nativeCreate",     "([B)J",   (void *) Pairing_Constructor},
            {"nativeMsg",        "(J)[B",   (void *) Pairing_Msg},
            {"nativeInitCipher", "(J[B)Z",  (void *) Pairing_InitCipher},
            {"nativeEncrypt",    "(J[B)[B", (void *) Pairing_Encrypt},
            {"nativeDecrypt",    "(J[B)[B", (void *) Pairing_Decrypt},
            {"nativeDestroy",    "(J)V",    (void *) Pairing_Destroy},
    };
    jclass clazz = env->FindClass("io/github/hypernotifyfix/core/adb/PairingNative");
    if (clazz == nullptr || env->RegisterNatives(clazz, methods, sizeof(methods) / sizeof(methods[0])) != JNI_OK) return -1;
    return JNI_VERSION_1_6;
}
