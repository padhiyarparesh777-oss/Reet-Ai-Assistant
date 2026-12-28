#include "config.h"

#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

#include <espeak-ng/speak_lib.h>

static pthread_mutex_t g_espeak_lock = PTHREAD_MUTEX_INITIALIZER;
static int g_initialized = 0;
static char g_current_voice[64] = {0};

typedef struct {
    char *data;
    size_t len;
    size_t cap;
} StrBuf;

static int sb_append(StrBuf *sb, const char *s, size_t n) {
    if (!s || n == 0) return 1;
    if (sb->len + n + 1 > sb->cap) {
        size_t new_cap = sb->cap ? sb->cap * 2 : 512;
        while (new_cap < sb->len + n + 1) {
            new_cap *= 2;
        }
        char *next = (char *)realloc(sb->data, new_cap);
        if (!next) return 0;
        sb->data = next;
        sb->cap = new_cap;
    }
    memcpy(sb->data + sb->len, s, n);
    sb->len += n;
    sb->data[sb->len] = '\0';
    return 1;
}

JNIEXPORT jint JNICALL
Java_com_reet_reetu2_voice_NativeEspeakG2p_nativeInit(
    JNIEnv *env,
    jclass clazz,
    jstring jDataPath
) {
    (void)clazz;
    if (!jDataPath) return -1;
    const char *data_path = (*env)->GetStringUTFChars(env, jDataPath, NULL);
    if (!data_path) return -1;

    pthread_mutex_lock(&g_espeak_lock);
    int result = 0;
    if (!g_initialized) {
        int sr = espeak_Initialize(
            AUDIO_OUTPUT_SYNCHRONOUS,
            0,
            data_path,
            espeakINITIALIZE_DONT_EXIT
        );
        if (sr <= 0) {
            result = -2;
        } else {
            g_initialized = 1;
            g_current_voice[0] = '\0';
            result = sr;
        }
    } else {
        result = 22050;
    }
    pthread_mutex_unlock(&g_espeak_lock);
    (*env)->ReleaseStringUTFChars(env, jDataPath, data_path);
    return (jint)result;
}

JNIEXPORT jstring JNICALL
Java_com_reet_reetu2_voice_NativeEspeakG2p_nativeRawPhonemize(
    JNIEnv *env,
    jclass clazz,
    jstring jText,
    jstring jLang
) {
    (void)clazz;
    if (!jText || !jLang) return (*env)->NewStringUTF(env, "");

    const char *text = (*env)->GetStringUTFChars(env, jText, NULL);
    const char *lang = (*env)->GetStringUTFChars(env, jLang, NULL);
    if (!text || !lang) {
        if (text) (*env)->ReleaseStringUTFChars(env, jText, text);
        if (lang) (*env)->ReleaseStringUTFChars(env, jLang, lang);
        return (*env)->NewStringUTF(env, "");
    }

    pthread_mutex_lock(&g_espeak_lock);
    if (!g_initialized) {
        pthread_mutex_unlock(&g_espeak_lock);
        (*env)->ReleaseStringUTFChars(env, jText, text);
        (*env)->ReleaseStringUTFChars(env, jLang, lang);
        return (*env)->NewStringUTF(env, "");
    }

    if (strncmp(g_current_voice, lang, sizeof(g_current_voice) - 1) != 0) {
        if (espeak_SetVoiceByName(lang) == EE_OK) {
            strncpy(g_current_voice, lang, sizeof(g_current_voice) - 1);
            g_current_voice[sizeof(g_current_voice) - 1] = '\0';
        }
    }

    StrBuf sb = {NULL, 0, 0};
    sb_append(&sb, "", 0);
    const void *ptr = (const void *)text;
    /* phonememode: 0x02 = IPA, ('_' << 8) = separate phonemes within words by '_' */
    const int phoneme_mode = ('_' << 8) | 0x02;
    while (ptr != NULL) {
        const char *chunk = espeak_TextToPhonemes(&ptr, espeakCHARS_UTF8, phoneme_mode);
        if (chunk && chunk[0] != '\0') {
            if (sb.len > 0) sb_append(&sb, " ", 1);
            sb_append(&sb, chunk, strlen(chunk));
        }
    }
    pthread_mutex_unlock(&g_espeak_lock);

    (*env)->ReleaseStringUTFChars(env, jText, text);
    (*env)->ReleaseStringUTFChars(env, jLang, lang);

    jstring out = (*env)->NewStringUTF(env, sb.data ? sb.data : "");
    free(sb.data);
    return out;
}
