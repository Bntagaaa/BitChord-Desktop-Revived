#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#endif

#include "asio_engine.hpp"
#include "audio_common.hpp"
#include "wasapi_exclusive.hpp"
#include "win_utf.hpp"

#include <jni.h>

#include <atomic>
#include <condition_variable>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace {

using namespace bitchord::audio;

struct ActiveSession {
    OutputMode mode = OutputMode::Shared;
    NegotiatedFormat negotiated{};
    std::unique_ptr<WasapiExclusiveEngine> wasapi;
    std::unique_ptr<AsioEngine> asio;

    void close() {
        if (wasapi != nullptr) wasapi->close();
        if (asio != nullptr) asio->close();
    }
};

struct LostEvent {
    int64_t generation = 0;
    std::string reason;
};

JavaVM* g_jvm = nullptr;
jclass g_bridge_class = nullptr;
jmethodID g_on_stream_lost_mid = nullptr;

std::atomic<uintptr_t> g_hwnd{0};

std::mutex g_session_mutex;
std::shared_ptr<ActiveSession> g_session;

std::mutex g_meta_mutex;
std::string g_last_error;
std::string g_device_id;
std::string g_device_name;
std::string g_format_label;

std::mutex g_lost_mutex;
std::condition_variable g_lost_cv;
std::deque<LostEvent> g_lost_queue;
bool g_lost_stop = false;
std::thread g_lost_thread;

void ensure_bridge_cached(JNIEnv* env) {
    if (g_jvm == nullptr && env != nullptr) {
        env->GetJavaVM(&g_jvm);
    }
    if (env == nullptr || g_bridge_class != nullptr) return;
    jclass local_cls = env->FindClass("com/music/bitchord/desktop/DesktopWindowsNativeAudio");
    if (local_cls != nullptr) {
        g_bridge_class = static_cast<jclass>(env->NewGlobalRef(local_cls));
        env->DeleteLocalRef(local_cls);
        if (g_bridge_class != nullptr) {
            g_on_stream_lost_mid = env->GetStaticMethodID(
                g_bridge_class, "onStreamLost", "(JLjava/lang/String;)V");
        }
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
}

void lost_dispatcher_main() {
    while (true) {
        LostEvent evt;
        {
            std::unique_lock<std::mutex> lock(g_lost_mutex);
            g_lost_cv.wait(lock, [] { return g_lost_stop || !g_lost_queue.empty(); });
            if (g_lost_stop && g_lost_queue.empty()) {
                return;
            }
            evt = std::move(g_lost_queue.front());
            g_lost_queue.pop_front();
        }

        if (g_jvm == nullptr || g_bridge_class == nullptr || g_on_stream_lost_mid == nullptr) {
            continue;
        }

        JNIEnv* env = nullptr;
        bool attached_here = false;
        const jint get_rc = g_jvm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (get_rc == JNI_EDETACHED) {
            if (g_jvm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&env), nullptr) == JNI_OK) {
                attached_here = true;
            } else {
                env = nullptr;
            }
        }

        if (env != nullptr) {
            const std::wstring wreason = utf8_to_wide_win(evt.reason);
            jstring jreason = env->NewString(
                reinterpret_cast<const jchar*>(wreason.c_str()),
                static_cast<jsize>(wreason.size()));
            env->CallStaticVoidMethod(
                g_bridge_class,
                g_on_stream_lost_mid,
                static_cast<jlong>(evt.generation),
                jreason);
            if (jreason != nullptr) {
                env->DeleteLocalRef(jreason);
            }
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
            if (attached_here) {
                g_jvm->DetachCurrentThread();
            }
        }
    }
}

void start_lost_dispatcher_once() {
    std::lock_guard<std::mutex> lock(g_lost_mutex);
    if (!g_lost_thread.joinable()) {
        g_lost_stop = false;
        g_lost_thread = std::thread(lost_dispatcher_main);
    }
}

void enqueue_stream_lost(int64_t generation, const std::string& reason) {
    {
        std::lock_guard<std::mutex> lock(g_lost_mutex);
        if (g_lost_stop) return;
        g_lost_queue.push_back(LostEvent{generation, reason});
    }
    g_lost_cv.notify_one();
}

std::string jstring_to_utf8(JNIEnv* env, jstring jstr) {
    if (env == nullptr || jstr == nullptr) return {};
    const jsize len = env->GetStringLength(jstr);
    if (len <= 0) return {};
    const jchar* chars = env->GetStringChars(jstr, nullptr);
    if (chars == nullptr) return {};
    std::wstring wstr(reinterpret_cast<const wchar_t*>(chars), static_cast<size_t>(len));
    env->ReleaseStringChars(jstr, chars);
    return wide_to_utf8_win(wstr.c_str());
}

jstring utf8_to_jstring(JNIEnv* env, const std::string& str) {
    if (env == nullptr) return nullptr;
    if (str.empty()) return env->NewStringUTF("");
    const std::wstring wstr = utf8_to_wide_win(str);
    return env->NewString(
        reinterpret_cast<const jchar*>(wstr.c_str()),
        static_cast<jsize>(wstr.size()));
}

jobjectArray device_list_to_jarray(JNIEnv* env, const std::vector<AudioDeviceInfo>& devices) {
    jclass str_cls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(devices.size() * 2), str_cls, nullptr);
    for (size_t i = 0; i < devices.size(); ++i) {
        jstring id_j = utf8_to_jstring(env, devices[i].id);
        jstring name_j = utf8_to_jstring(env, devices[i].name);
        env->SetObjectArrayElement(arr, static_cast<jsize>(i * 2), id_j);
        env->SetObjectArrayElement(arr, static_cast<jsize>(i * 2 + 1), name_j);
        if (id_j != nullptr) env->DeleteLocalRef(id_j);
        if (name_j != nullptr) env->DeleteLocalRef(name_j);
    }
    return arr;
}

std::shared_ptr<ActiveSession> current_session() {
    std::lock_guard<std::mutex> lock(g_session_mutex);
    return g_session;
}

void set_last_error(const std::string& err) {
    std::lock_guard<std::mutex> lock(g_meta_mutex);
    g_last_error = err;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_jvm = vm;
    start_lost_dispatcher_once();
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*) {
    std::shared_ptr<ActiveSession> old;
    {
        std::lock_guard<std::mutex> lock(g_session_mutex);
        old = std::move(g_session);
    }
    if (old != nullptr) {
        old->close();
    }

    {
        std::lock_guard<std::mutex> lock(g_lost_mutex);
        g_lost_stop = true;
    }
    g_lost_cv.notify_all();
    if (g_lost_thread.joinable()) {
        g_lost_thread.join();
    }
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeSetHwnd(
    JNIEnv* env, jclass, jlong hwnd_ptr) {
    ensure_bridge_cached(env);
    g_hwnd.store(static_cast<uintptr_t>(hwnd_ptr), std::memory_order_release);
}

JNIEXPORT jobjectArray JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeListWasapiDevices(
    JNIEnv* env, jclass) {
    ensure_bridge_cached(env);
    return device_list_to_jarray(env, list_wasapi_devices());
}

JNIEXPORT jobjectArray JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeListAsioDrivers(
    JNIEnv* env, jclass) {
    ensure_bridge_cached(env);
    return device_list_to_jarray(env, list_asio_drivers());
}

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeOpenAsioPanel(
    JNIEnv* env, jclass, jstring device_id) {
    ensure_bridge_cached(env);
    std::string err;
    const std::string id = jstring_to_utf8(env, device_id);
    const bool ok = open_asio_control_panel(id, g_hwnd.load(std::memory_order_acquire), err);
    set_last_error(ok ? std::string() : err);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativePrepare(
    JNIEnv* env,
    jclass,
    jint mode,
    jstring device_id,
    jint sample_rate,
    jint channels,
    jint bit_depth,
    jboolean exact_rate_only,
    jlong generation) {
    ensure_bridge_cached(env);
    start_lost_dispatcher_once();

    std::shared_ptr<ActiveSession> prev;
    {
        std::lock_guard<std::mutex> lock(g_session_mutex);
        prev = std::move(g_session);
    }
    if (prev != nullptr) {
        prev->close();
        prev.reset();
    }

    const std::string dev_id = jstring_to_utf8(env, device_id);
    const OutputMode target_mode = (mode == static_cast<jint>(OutputMode::Asio))
        ? OutputMode::Asio
        : OutputMode::WasapiExclusive;

    auto session = std::make_shared<ActiveSession>();
    session->mode = target_mode;

    std::string err;
    bool ok = false;
    auto lost_cb = [](int64_t gen, const std::string& reason) {
        enqueue_stream_lost(gen, reason);
    };

    if (target_mode == OutputMode::Asio) {
        session->asio = std::make_unique<AsioEngine>();
        ok = session->asio->prepare(
            dev_id,
            g_hwnd.load(std::memory_order_acquire),
            static_cast<uint32_t>(std::max<jint>(sample_rate, 8000)),
            static_cast<uint32_t>(std::max<jint>(channels, 1)),
            exact_rate_only == JNI_TRUE,
            static_cast<int64_t>(generation),
            lost_cb,
            session->negotiated,
            err);
    } else {
        session->wasapi = std::make_unique<WasapiExclusiveEngine>();
        ok = session->wasapi->prepare(
            dev_id,
            static_cast<uint32_t>(std::max<jint>(sample_rate, 8000)),
            static_cast<uint32_t>(std::max<jint>(channels, 1)),
            static_cast<uint32_t>(std::max<jint>(bit_depth, 0)),
            exact_rate_only == JNI_TRUE,
            static_cast<int64_t>(generation),
            lost_cb,
            session->negotiated,
            err);
    }

    jint values[10] = {};
    if (ok) {
        {
            std::lock_guard<std::mutex> lock(g_meta_mutex);
            g_last_error.clear();
            g_device_id = session->negotiated.device_id;
            g_device_name = session->negotiated.device_name;
            g_format_label = format_label(session->negotiated.sample_format);
        }
        {
            std::lock_guard<std::mutex> lock(g_session_mutex);
            g_session = session;
        }
        values[0] = 1;
        values[1] = static_cast<jint>(session->negotiated.mode);
        values[2] = static_cast<jint>(session->negotiated.sample_rate);
        values[3] = static_cast<jint>(session->negotiated.channels);
        values[4] = static_cast<jint>(session->negotiated.valid_bits);
        values[5] = static_cast<jint>(session->negotiated.container_bytes);
        values[6] = session->negotiated.is_float ? 1 : 0;
        values[7] = static_cast<jint>(session->negotiated.buffer_frames);
        values[8] = static_cast<jint>(session->negotiated.buffer_ms);
        values[9] = static_cast<jint>(session->negotiated.ring_ms);
    } else {
        session->close();
        {
            std::lock_guard<std::mutex> lock(g_meta_mutex);
            g_last_error = err;
            g_device_id.clear();
            g_device_name.clear();
            g_format_label.clear();
        }
        values[0] = 0;
    }

    jintArray arr = env->NewIntArray(10);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 10, values);
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeStart(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return JNI_FALSE;
    if (session->wasapi != nullptr) return session->wasapi->start() ? JNI_TRUE : JNI_FALSE;
    if (session->asio != nullptr) return session->asio->start() ? JNI_TRUE : JNI_FALSE;
    return JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeWriteDirect(
    JNIEnv* env, jclass, jobject buffer, jint sample_count, jfloat gain) {
    auto session = current_session();
    if (session == nullptr || buffer == nullptr || sample_count <= 0) return 0;

    auto* raw = static_cast<const float*>(env->GetDirectBufferAddress(buffer));
    const jlong cap_bytes = env->GetDirectBufferCapacity(buffer);
    if (raw == nullptr || cap_bytes <= 0) return 0;

    const size_t max_samples = static_cast<size_t>(cap_bytes) / sizeof(float);
    const size_t count = std::min(static_cast<size_t>(sample_count), max_samples);

    size_t pushed_samples = 0;
    if (session->wasapi != nullptr) {
        session->wasapi->set_gain(static_cast<float>(gain));
        pushed_samples = session->wasapi->push_pcm(raw, count);
    } else if (session->asio != nullptr) {
        session->asio->set_gain(static_cast<float>(gain));
        pushed_samples = session->asio->push_pcm(raw, count);
    }

    const size_t written_bytes = pushed_samples * session->negotiated.container_bytes;
    return static_cast<jint>(written_bytes);
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeWrite(
    JNIEnv* env, jclass, jfloatArray samples, jint sample_count, jfloat gain) {
    auto session = current_session();
    if (session == nullptr || samples == nullptr || sample_count <= 0) return 0;

    const jsize available = env->GetArrayLength(samples);
    const jint safe_count = std::min(sample_count, available);
    if (safe_count <= 0) return 0;

    jboolean copied = JNI_FALSE;
    float* ptr = env->GetFloatArrayElements(samples, &copied);
    if (ptr == nullptr) return 0;

    size_t pushed_samples = 0;
    if (session->wasapi != nullptr) {
        session->wasapi->set_gain(static_cast<float>(gain));
        pushed_samples = session->wasapi->push_pcm(ptr, static_cast<size_t>(safe_count));
    } else if (session->asio != nullptr) {
        session->asio->set_gain(static_cast<float>(gain));
        pushed_samples = session->asio->push_pcm(ptr, static_cast<size_t>(safe_count));
    }
    env->ReleaseFloatArrayElements(samples, ptr, JNI_ABORT);

    const size_t written_bytes = pushed_samples * session->negotiated.container_bytes;
    return static_cast<jint>(written_bytes);
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeSetGain(
    JNIEnv*, jclass, jfloat gain) {
    auto session = current_session();
    if (session == nullptr) return;
    if (session->wasapi != nullptr) session->wasapi->set_gain(static_cast<float>(gain));
    if (session->asio != nullptr) session->asio->set_gain(static_cast<float>(gain));
}

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeFramesPlayed(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return 0;
    if (session->wasapi != nullptr) return static_cast<jlong>(session->wasapi->frames_played());
    if (session->asio != nullptr) return static_cast<jlong>(session->asio->frames_played());
    return 0;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativePause(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return;
    if (session->wasapi != nullptr) session->wasapi->pause();
    if (session->asio != nullptr) session->asio->pause();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeResume(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return;
    if (session->wasapi != nullptr) session->wasapi->resume();
    if (session->asio != nullptr) session->asio->resume();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeFlush(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return;
    if (session->wasapi != nullptr) session->wasapi->flush();
    if (session->asio != nullptr) session->asio->flush();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeDrain(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return;
    if (session->wasapi != nullptr) session->wasapi->drain();
    if (session->asio != nullptr) session->asio->drain();
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeClose(JNIEnv*, jclass) {
    std::shared_ptr<ActiveSession> prev;
    {
        std::lock_guard<std::mutex> lock(g_session_mutex);
        prev = std::move(g_session);
    }
    if (prev != nullptr) {
        prev->close();
    }
    {
        std::lock_guard<std::mutex> lock(g_meta_mutex);
        g_device_id.clear();
        g_device_name.clear();
        g_format_label.clear();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeIsOpen(JNIEnv*, jclass) {
    auto session = current_session();
    if (session == nullptr) return JNI_FALSE;
    if (session->wasapi != nullptr) return session->wasapi->is_open() ? JNI_TRUE : JNI_FALSE;
    if (session->asio != nullptr) return session->asio->is_open() ? JNI_TRUE : JNI_FALSE;
    return JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeDeviceId(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_meta_mutex);
    return utf8_to_jstring(env, g_device_id);
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeDeviceName(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_meta_mutex);
    return utf8_to_jstring(env, g_device_name);
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeFormatLabel(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_meta_mutex);
    return utf8_to_jstring(env, g_format_label);
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsNativeAudio_nativeLastError(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_meta_mutex);
    return utf8_to_jstring(env, g_last_error);
}

}  // extern "C"
