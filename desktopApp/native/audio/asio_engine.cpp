#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#endif

#include "asio_engine.hpp"
#include "win_utf.hpp"

#include <objbase.h>

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <future>
#include <vector>

namespace bitchord::audio {

namespace {

constexpr int32_t kAseOk = 0;
constexpr int32_t kAseSuccess = 0x3f4847a0;
constexpr int32_t kAseNotPresent = -1000;

constexpr int32_t kAsioSelectorSupported = 1;
constexpr int32_t kAsioEngineVersion = 2;
constexpr int32_t kAsioResetRequest = 3;
constexpr int32_t kAsioBufferSizeChange = 4;
constexpr int32_t kAsioResyncRequest = 5;
constexpr int32_t kAsioLatenciesChanged = 6;
constexpr int32_t kAsioSupportsTimeInfo = 7;

#ifdef _WIN64
#define ASIO_CALL __stdcall
#else
#define ASIO_CALL __attribute__((thiscall))
#endif

#pragma pack(push, 4)

struct AsioSamples {
    uint32_t hi;
    uint32_t lo;
};

struct AsioTimeStamp {
    uint32_t hi;
    uint32_t lo;
};

struct AsioClockSource {
    int32_t index;
    int32_t associatedChannel;
    int32_t associatedGroup;
    int32_t isCurrentSource;
    char name[32];
};

struct AsioChannelInfo {
    int32_t channel;
    int32_t isInput;
    int32_t isActive;
    int32_t channelGroup;
    int32_t sampleType;
    char name[32];
};

struct AsioBufferInfo {
    int32_t isInput;
    int32_t channelNum;
    void* buffers[2];
};

struct AsioTimeInfo {
    double speed;
    AsioTimeStamp systemTime;
    AsioSamples samplePosition;
    double sampleRate;
    uint32_t flags;
    char reserved[12];
};

struct AsioTimeCode {
    double speed;
    AsioSamples timeCodeSamples;
    uint32_t flags;
    char future[64];
};

struct AsioTime {
    int32_t reserved[4];
    AsioTimeInfo timeInfo;
    AsioTimeCode timeCode;
};

#pragma pack(pop)

static_assert(sizeof(AsioSamples) == 8, "AsioSamples ABI size mismatch");
static_assert(sizeof(AsioTimeStamp) == 8, "AsioTimeStamp ABI size mismatch");
static_assert(sizeof(AsioClockSource) == 48, "AsioClockSource ABI size mismatch");
static_assert(sizeof(AsioChannelInfo) == 52, "AsioChannelInfo ABI size mismatch");
static_assert(sizeof(AsioTimeInfo) == 48, "AsioTimeInfo ABI size mismatch");
static_assert(sizeof(AsioTimeCode) == 84, "AsioTimeCode ABI size mismatch");
static_assert(sizeof(AsioTime) == 148, "AsioTime ABI size mismatch");
#ifdef _WIN64
static_assert(sizeof(AsioBufferInfo) == 24, "AsioBufferInfo x64 ABI size mismatch");
#endif

struct AsioCallbacks {
    void (*bufferSwitch)(int32_t doubleBufferIndex, int32_t directProcess);
    void (*sampleRateDidChange)(double sRate);
    int32_t (*asioMessage)(int32_t selector, int32_t value, void* message, double* opt);
    AsioTime* (*bufferSwitchTimeInfo)(AsioTime* params, int32_t doubleBufferIndex, int32_t directProcess);
};

// Exact 24-slot COM/C++ IASIO vtable matching Steinberg ASIO SDK.
struct IAsioVtbl {
    HRESULT (__stdcall* QueryInterface)(void* raw, REFIID riid, void** ppv);
    ULONG (__stdcall* AddRef)(void* raw);
    ULONG (__stdcall* Release)(void* raw);
    int32_t (ASIO_CALL* init)(void* raw, void* sysHandle);
    void (ASIO_CALL* getDriverName)(void* raw, char* name);
    int32_t (ASIO_CALL* getDriverVersion)(void* raw);
    void (ASIO_CALL* getErrorMessage)(void* raw, char* string);
    int32_t (ASIO_CALL* start)(void* raw);
    int32_t (ASIO_CALL* stop)(void* raw);
    int32_t (ASIO_CALL* getChannels)(void* raw, int32_t* numInputChannels, int32_t* numOutputChannels);
    int32_t (ASIO_CALL* getLatencies)(void* raw, int32_t* inputLatency, int32_t* outputLatency);
    int32_t (ASIO_CALL* getBufferSize)(void* raw, int32_t* minSize, int32_t* maxSize, int32_t* preferredSize, int32_t* granularity);
    int32_t (ASIO_CALL* canSampleRate)(void* raw, double sampleRate);
    int32_t (ASIO_CALL* getSampleRate)(void* raw, double* sampleRate);
    int32_t (ASIO_CALL* setSampleRate)(void* raw, double sampleRate);
    int32_t (ASIO_CALL* getClockSources)(void* raw, AsioClockSource* clocks, int32_t* numSources);
    int32_t (ASIO_CALL* setClockSource)(void* raw, int32_t reference);
    int32_t (ASIO_CALL* getSamplePosition)(void* raw, AsioSamples* sPos, AsioTimeStamp* tStamp);
    int32_t (ASIO_CALL* getChannelInfo)(void* raw, AsioChannelInfo* info);
    int32_t (ASIO_CALL* createBuffers)(void* raw, AsioBufferInfo* bufferInfos, int32_t numChannels, int32_t bufferSize, AsioCallbacks* callbacks);
    int32_t (ASIO_CALL* disposeBuffers)(void* raw);
    int32_t (ASIO_CALL* controlPanel)(void* raw);
    int32_t (ASIO_CALL* future)(void* raw, int32_t selector, void* opt);
    int32_t (ASIO_CALL* outputReady)(void* raw);
};

inline const IAsioVtbl* asio_vtbl(void* raw) noexcept {
    return *reinterpret_cast<const IAsioVtbl* const*>(raw);
}

inline bool asio_ok(int32_t err) noexcept {
    return err == kAseOk || err == kAseSuccess;
}

std::string asio_error_string(void* raw, int32_t err, const char* op) {
    char drv_msg[128] = {};
    if (raw != nullptr) {
        asio_vtbl(raw)->getErrorMessage(raw, drv_msg);
        drv_msg[sizeof(drv_msg) - 1] = '\0';
    }
    char buf[256] = {};
    if (drv_msg[0] != '\0') {
        std::snprintf(buf, sizeof(buf), "%s failed (ASIO %d: %s)", op, err, drv_msg);
    } else {
        std::snprintf(buf, sizeof(buf), "%s failed (ASIO error %d)", op, err);
    }
    return std::string(buf);
}

bool map_asio_sample_type(int32_t sample_type, SampleFormat& out_fmt) noexcept {
    switch (sample_type) {
        case 0: out_fmt = SampleFormat::I16Be; return true;      // ASIOSTInt16MSB
        case 1: out_fmt = SampleFormat::I24Be; return true;      // ASIOSTInt24MSB
        case 2: out_fmt = SampleFormat::I32Be; return true;      // ASIOSTInt32MSB
        case 3: out_fmt = SampleFormat::F32Be; return true;      // ASIOSTFloat32MSB
        case 4: out_fmt = SampleFormat::F64Be; return true;      // ASIOSTFloat64MSB
        case 8: out_fmt = SampleFormat::I32Msb16; return true;   // ASIOSTInt32MSB16
        case 9: out_fmt = SampleFormat::I32Msb18; return true;   // ASIOSTInt32MSB18
        case 10: out_fmt = SampleFormat::I32Msb20; return true;  // ASIOSTInt32MSB20
        case 11: out_fmt = SampleFormat::I32Msb24; return true;  // ASIOSTInt32MSB24
        case 16: out_fmt = SampleFormat::I16; return true;       // ASIOSTInt16LSB
        case 17: out_fmt = SampleFormat::I24; return true;       // ASIOSTInt24LSB
        case 18: out_fmt = SampleFormat::I32; return true;       // ASIOSTInt32LSB
        case 19: out_fmt = SampleFormat::F32; return true;       // ASIOSTFloat32LSB
        case 20: out_fmt = SampleFormat::F64; return true;       // ASIOSTFloat64LSB
        case 24: out_fmt = SampleFormat::I32Lsb16; return true;  // ASIOSTInt32LSB16
        case 25: out_fmt = SampleFormat::I32Lsb18; return true;  // ASIOSTInt32LSB18
        case 26: out_fmt = SampleFormat::I32Lsb20; return true;  // ASIOSTInt32LSB20
        case 27: out_fmt = SampleFormat::I32Lsb24; return true;  // ASIOSTInt32LSB24
        default: return false;
    }
}

std::vector<int32_t> candidate_asio_buffer_sizes(
    int32_t min_buf, int32_t max_buf, int32_t pref_buf, int32_t gran) {
    const int32_t safe_min = std::max<int32_t>(min_buf, 1);
    const int32_t safe_max = std::max<int32_t>(safe_min, max_buf);
    const int32_t clamped_pref = (pref_buf > 0)
        ? std::clamp<int32_t>(pref_buf, safe_min, safe_max)
        : safe_min;

    int32_t aligned = clamped_pref;
    if (gran == -1 && safe_min > 0) {
        int32_t p = 1;
        while (p < clamped_pref && (p << 1) <= safe_max) {
            p <<= 1;
        }
        if (p < safe_min) {
            while (p < safe_min && (p << 1) <= safe_max) {
                p <<= 1;
            }
        }
        aligned = std::clamp<int32_t>(p, safe_min, safe_max);
    } else if (gran > 0 && clamped_pref > safe_min) {
        const int32_t offset = clamped_pref - safe_min;
        aligned = std::clamp<int32_t>(safe_min + (offset / gran) * gran, safe_min, safe_max);
    }

    std::vector<int32_t> out;
    auto push = [&out](int32_t v) {
        if (v > 0 && std::find(out.begin(), out.end(), v) == out.end()) {
            out.push_back(v);
        }
    };
    push(aligned);
    push(clamped_pref);
    push(safe_min);
    return out;
}

void pump_win32_messages() noexcept {
    MSG msg{};
    while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
        TranslateMessage(&msg);
        DispatchMessageW(&msg);
    }
}

HWND owner_hwnd(uintptr_t hwnd_ptr) noexcept {
    HWND hwnd = reinterpret_cast<HWND>(hwnd_ptr);
    if (hwnd != nullptr && IsWindow(hwnd)) {
        return hwnd;
    }
    return GetDesktopWindow();
}

std::string ascii_lower(std::string s) {
    for (char& ch : s) {
        ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    }
    return s;
}

std::wstring read_reg_string(HKEY key, const wchar_t* value_name) {
    DWORD type = 0;
    DWORD bytes = 0;
    if (RegQueryValueExW(key, value_name, nullptr, &type, nullptr, &bytes) != ERROR_SUCCESS ||
        (type != REG_SZ && type != REG_EXPAND_SZ) || bytes < sizeof(wchar_t)) {
        return {};
    }
    std::wstring buf(bytes / sizeof(wchar_t), L'\0');
    if (RegQueryValueExW(key, value_name, nullptr, &type, reinterpret_cast<LPBYTE>(buf.data()), &bytes) != ERROR_SUCCESS) {
        return {};
    }
    while (!buf.empty() && buf.back() == L'\0') {
        buf.pop_back();
    }
    return buf;
}

std::string format_clsid_utf8(REFCLSID clsid) {
    LPOLESTR str = nullptr;
    if (FAILED(StringFromCLSID(clsid, &str)) || str == nullptr) {
        return {};
    }
    std::string utf8 = wide_to_utf8_win(str);
    CoTaskMemFree(str);
    return utf8;
}

struct ComStaScope {
    HRESULT hr = E_FAIL;
    explicit ComStaScope() : hr(CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED)) {}
    ~ComStaScope() {
        if (hr == S_OK || hr == S_FALSE) {
            CoUninitialize();
        }
    }
    bool ready() const noexcept {
        return SUCCEEDED(hr) || hr == RPC_E_CHANGED_MODE;
    }
};

struct CallbackData {
    std::unique_ptr<SampleRing> ring;
    std::vector<AsioBufferInfo> buffer_infos;
    std::vector<SampleFormat> channel_formats;
    std::vector<float> scratch;
    uint32_t channels = 0;
    uint32_t buffer_size = 0;
    int64_t generation = 0;
    std::atomic<void*> iasio_raw{nullptr};
    std::atomic<bool> use_output_ready{true};
    std::atomic<bool> paused{false};
    std::atomic<bool> closing{false};
    std::atomic<bool> flush_requested{false};
    std::atomic<float> gain{1.0f};
    std::atomic<uint64_t>* frames_played = nullptr;
    std::atomic<uint32_t>* callbacks_seen = nullptr;
    std::atomic<bool>* stream_lost = nullptr;
    std::atomic<bool> reset_sent{false};
    LostCallback on_lost;
};

// Static immortal slot so even late vendor callbacks outside active playback cannot UAF.
struct StaticAsioSlot {
    std::atomic<bool> active{false};
    std::atomic<uint32_t> in_callback{0};
    std::atomic<CallbackData*> data{nullptr};
};

StaticAsioSlot g_asio_slot;
std::mutex g_active_engine_mutex;
AsioEngine* g_active_engine = nullptr;

struct CallbackGuard {
    std::atomic<uint32_t>& counter;
    explicit CallbackGuard(std::atomic<uint32_t>& c) noexcept : counter(c) {
        counter.fetch_add(1, std::memory_order_acq_rel);
    }
    ~CallbackGuard() {
        counter.fetch_sub(1, std::memory_order_acq_rel);
    }
};

void fire_lost_once(CallbackData* d, const std::string& reason) {
    if (d == nullptr || d->closing.load(std::memory_order_acquire)) return;
    if (d->stream_lost != nullptr) {
        d->stream_lost->store(true, std::memory_order_release);
    }
    bool expected = false;
    if (d->reset_sent.compare_exchange_strong(expected, true, std::memory_order_acq_rel)) {
        if (d->on_lost) {
            d->on_lost(d->generation, reason);
        }
    }
}

extern "C" void asio_buffer_switch(int32_t double_buffer_index, int32_t /*direct_process*/) {
    CallbackGuard guard(g_asio_slot.in_callback);
    if (!g_asio_slot.active.load(std::memory_order_acquire)) return;
    CallbackData* d = g_asio_slot.data.load(std::memory_order_acquire);
    if (d == nullptr) return;

    if (d->callbacks_seen != nullptr) {
        d->callbacks_seen->fetch_add(1, std::memory_order_relaxed);
    }

    if (d->flush_requested.exchange(false, std::memory_order_acq_rel) && d->ring != nullptr) {
        d->ring->consumer_discard_all();
    }

    const int half = (double_buffer_index == 0) ? 0 : 1;
    const uint32_t frames = d->buffer_size;
    const uint32_t channels = d->channels;
    const size_t total_samples = static_cast<size_t>(frames) * channels;

    size_t popped = 0;
    if (d->paused.load(std::memory_order_acquire) || d->ring == nullptr) {
        std::fill(d->scratch.begin(), d->scratch.end(), 0.0f);
    } else {
        popped = d->ring->pop_or_zero(d->scratch.data(), total_samples);
    }

    const float gain = d->gain.load(std::memory_order_relaxed);
    for (uint32_t ch = 0; ch < channels; ++ch) {
        auto* dst = static_cast<uint8_t*>(d->buffer_infos[ch].buffers[half]);
        if (dst == nullptr) continue;
        write_planar_channel(
            d->scratch.data(),
            ch,
            channels,
            frames,
            dst,
            gain,
            d->channel_formats[ch]);
    }

    if (popped > 0 && d->frames_played != nullptr) {
        d->frames_played->fetch_add(popped / channels, std::memory_order_relaxed);
    }

    if (d->use_output_ready.load(std::memory_order_relaxed) &&
        g_asio_slot.active.load(std::memory_order_acquire)) {
        void* raw = d->iasio_raw.load(std::memory_order_acquire);
        if (raw != nullptr) {
            const int32_t rc = asio_vtbl(raw)->outputReady(raw);
            if (rc == kAseNotPresent) {
                d->use_output_ready.store(false, std::memory_order_relaxed);
            }
        }
    }
}

extern "C" AsioTime* asio_buffer_switch_time_info(
    AsioTime* params, int32_t double_buffer_index, int32_t direct_process) {
    asio_buffer_switch(double_buffer_index, direct_process);
    return params;
}

extern "C" void asio_sample_rate_did_change(double s_rate) {
    CallbackGuard guard(g_asio_slot.in_callback);
    if (!g_asio_slot.active.load(std::memory_order_acquire)) return;
    CallbackData* d = g_asio_slot.data.load(std::memory_order_acquire);
    if (d == nullptr) return;
    char buf[96] = {};
    std::snprintf(buf, sizeof(buf), "ASIO sample rate changed to %.0f Hz", s_rate);
    fire_lost_once(d, buf);
}

extern "C" int32_t asio_message(int32_t selector, int32_t value, void* /*message*/, double* /*opt*/) {
    switch (selector) {
        case kAsioSelectorSupported: {
            switch (value) {
                case kAsioEngineVersion:
                case kAsioResetRequest:
                case kAsioBufferSizeChange:
                case kAsioResyncRequest:
                case kAsioLatenciesChanged:
                case kAsioSupportsTimeInfo:
                    return 1;
                default:
                    return 0;
            }
        }
        case kAsioEngineVersion:
            return 2;
        case kAsioSupportsTimeInfo:
            return 1;
        case kAsioResetRequest: {
            CallbackGuard guard(g_asio_slot.in_callback);
            CallbackData* d = g_asio_slot.data.load(std::memory_order_acquire);
            if (g_asio_slot.active.load(std::memory_order_acquire) && d != nullptr) {
                fire_lost_once(d, "ASIO driver requested a reset");
            }
            return 1;
        }
        case kAsioBufferSizeChange: {
            CallbackGuard guard(g_asio_slot.in_callback);
            CallbackData* d = g_asio_slot.data.load(std::memory_order_acquire);
            if (g_asio_slot.active.load(std::memory_order_acquire) && d != nullptr) {
                fire_lost_once(d, "ASIO driver buffer size changed");
            }
            return 1;
        }
        case kAsioResyncRequest:
        case kAsioLatenciesChanged:
            return 1;
        default:
            return 0;
    }
}

AsioCallbacks g_asio_callbacks = {
    &asio_buffer_switch,
    &asio_sample_rate_did_change,
    &asio_message,
    &asio_buffer_switch_time_info,
};

bool resolve_asio_driver(
    const std::string& device_id,
    CLSID& out_clsid,
    std::string& out_canonical_id,
    std::string& out_name,
    std::string& out_error) {
    const auto drivers = list_asio_drivers();
    std::string stripped = device_id;
    constexpr const char* kPrefix = "asio:";
    if (stripped.rfind(kPrefix, 0) == 0) {
        stripped = stripped.substr(std::strlen(kPrefix));
    }

    if (stripped.empty()) {
        if (drivers.empty()) {
            out_error = "No ASIO drivers are registered in HKLM\\SOFTWARE\\ASIO";
            return false;
        }
        stripped = drivers.front().id.substr(std::strlen(kPrefix));
        out_name = drivers.front().name;
    }

    const std::wstring wide_clsid = utf8_to_wide_win(stripped);
    if (!wide_clsid.empty() && CLSIDFromString(wide_clsid.c_str(), &out_clsid) == S_OK) {
        out_canonical_id = "asio:" + format_clsid_utf8(out_clsid);
        for (const auto& d : drivers) {
            if (ascii_lower(d.id) == ascii_lower(out_canonical_id)) {
                out_name = d.name;
                out_canonical_id = d.id;
                break;
            }
        }
        if (out_name.empty()) {
            out_name = out_canonical_id;
        }
        return true;
    }

    // Also accept matching by driver name cleanly.
    const std::string needle = ascii_lower(stripped);
    for (const auto& d : drivers) {
        if (ascii_lower(d.name) == needle || ascii_lower(d.id) == needle) {
            const std::wstring w = utf8_to_wide_win(d.id.substr(std::strlen(kPrefix)));
            if (CLSIDFromString(w.c_str(), &out_clsid) == S_OK) {
                out_canonical_id = d.id;
                out_name = d.name;
                return true;
            }
        }
    }

    out_error = "Unknown or unregistered ASIO driver: " + device_id;
    return false;
}

}  // namespace

struct AsioEngine::Impl {
    std::string active_canonical_id;
    std::unique_ptr<CallbackData> callback_data;
};

std::vector<AudioDeviceInfo> list_asio_drivers() {
    std::vector<AudioDeviceInfo> out;
    HKEY asio_root = nullptr;
    if (RegOpenKeyExW(
            HKEY_LOCAL_MACHINE,
            L"SOFTWARE\\ASIO",
            0,
            KEY_READ | KEY_WOW64_64KEY,
            &asio_root) != ERROR_SUCCESS || asio_root == nullptr) {
        return out;
    }

    for (DWORD index = 0;; ++index) {
        wchar_t subkey_name[256] = {};
        DWORD subkey_len = 256;
        const LONG enum_rc = RegEnumKeyExW(
            asio_root, index, subkey_name, &subkey_len, nullptr, nullptr, nullptr, nullptr);
        if (enum_rc == ERROR_NO_MORE_ITEMS) break;
        if (enum_rc != ERROR_SUCCESS) continue;

        HKEY subkey = nullptr;
        if (RegOpenKeyExW(asio_root, subkey_name, 0, KEY_READ | KEY_WOW64_64KEY, &subkey) != ERROR_SUCCESS ||
            subkey == nullptr) {
            continue;
        }

        const std::wstring clsid_w = read_reg_string(subkey, L"CLSID");
        CLSID clsid{};
        if (!clsid_w.empty() && CLSIDFromString(clsid_w.c_str(), &clsid) == S_OK) {
            const std::wstring desc_w = read_reg_string(subkey, L"Description");
            std::string name = wide_to_utf8_win(desc_w.empty() ? subkey_name : desc_w.c_str());
            if (name.empty()) {
                name = wide_to_utf8_win(subkey_name);
            }
            const std::string norm_clsid = format_clsid_utf8(clsid);
            if (!norm_clsid.empty()) {
                out.push_back(AudioDeviceInfo{
                    "asio:" + norm_clsid,
                    std::move(name),
                });
            }
        }
        RegCloseKey(subkey);
    }

    RegCloseKey(asio_root);

    std::sort(out.begin(), out.end(), [](const AudioDeviceInfo& a, const AudioDeviceInfo& b) {
        return ascii_lower(a.name) < ascii_lower(b.name);
    });
    return out;
}

bool open_asio_control_panel(const std::string& device_id, uintptr_t hwnd_ptr, std::string& out_error) {
    {
        std::lock_guard<std::mutex> lock(g_active_engine_mutex);
        bool matched = false;
        if (g_active_engine != nullptr) {
            const bool ok = g_active_engine->open_panel_if_active(device_id, matched, out_error);
            if (matched) {
                return ok;
            }
        }
    }

    CLSID clsid{};
    std::string canonical_id;
    std::string name;
    if (!resolve_asio_driver(device_id, clsid, canonical_id, name, out_error)) {
        return false;
    }

    std::promise<bool> promise;
    std::future<bool> fut = promise.get_future();

    std::thread sta_thread([clsid, hwnd_ptr, &promise, &out_error]() {
        ComStaScope com;
        if (!com.ready()) {
            out_error = format_hresult("ASIO STA COM initialization", com.hr);
            promise.set_value(false);
            return;
        }

        void* raw = nullptr;
        const HRESULT hr = CoCreateInstance(clsid, nullptr, CLSCTX_INPROC_SERVER, clsid, &raw);
        if (FAILED(hr) || raw == nullptr) {
            out_error = format_hresult("ASIO CoCreateInstance", hr);
            promise.set_value(false);
            return;
        }

        if (asio_vtbl(raw)->init(raw, owner_hwnd(hwnd_ptr)) == 0) {
            out_error = asio_error_string(raw, -1, "ASIO init");
            asio_vtbl(raw)->Release(raw);
            promise.set_value(false);
            return;
        }

        const int32_t rc = asio_vtbl(raw)->controlPanel(raw);
        if (!asio_ok(rc)) {
            out_error = asio_error_string(raw, rc, "ASIO controlPanel");
            asio_vtbl(raw)->Release(raw);
            promise.set_value(false);
            return;
        }

        promise.set_value(true);

        // Keep Win32 message pump alive ~10s for modeless ASIO driver control panels.
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(10);
        while (std::chrono::steady_clock::now() < deadline) {
            pump_win32_messages();
            Sleep(25);
        }

        asio_vtbl(raw)->Release(raw);
    });

    const bool ok = fut.get();
    sta_thread.detach();
    return ok;
}

AsioProbeResult probe_asio_driver(const std::string& device_id, uintptr_t hwnd_ptr, uint32_t want_rate) {
    AsioProbeResult res{};
    CLSID clsid{};
    if (!resolve_asio_driver(device_id, clsid, res.device_id, res.device_name, res.message)) {
        return res;
    }

    AsioEngine engine;
    NegotiatedFormat neg{};
    std::string err;
    std::atomic<bool> lost{false};
    std::string lost_reason;

    if (!engine.prepare(
            res.device_id,
            hwnd_ptr,
            want_rate,
            2u,
            false,
            1,
            [&lost, &lost_reason](int64_t, const std::string& reason) {
                lost.store(true, std::memory_order_release);
                lost_reason = reason;
            },
            neg,
            err)) {
        res.message = err;
        return res;
    }

    res.prepared = true;
    res.sample_rate = neg.sample_rate;
    res.channels = neg.channels;
    res.buffer_frames = neg.buffer_frames;
    res.format_label = format_label(neg.sample_format);

    // Push 250ms of quiet -60dBFS 440Hz sine
    const uint32_t frames = neg.sample_rate / 4u;
    std::vector<float> sine(static_cast<size_t>(frames) * neg.channels, 0.0f);
    for (uint32_t f = 0; f < frames; ++f) {
        const float v = 0.001f * std::sin(2.0f * 3.1415926535f * 440.0f * f / neg.sample_rate);
        for (uint32_t ch = 0; ch < neg.channels; ++ch) {
            sine[static_cast<size_t>(f) * neg.channels + ch] = v;
        }
    }

    engine.push_pcm(sine.data(), sine.size());
    res.started = engine.start();
    Sleep(350);

    res.frames_played = engine.frames_played();
    res.callbacks_seen = engine.callbacks_seen();
    if (lost.load(std::memory_order_acquire) && res.message.empty()) {
        res.message = lost_reason;
    }
    engine.close();
    return res;
}

AsioEngine::AsioEngine() = default;

AsioEngine::~AsioEngine() {
    close();
    negotiated_ = NegotiatedFormat{};
}

bool AsioEngine::prepare(
    const std::string& device_id,
    uintptr_t hwnd_ptr,
    uint32_t want_rate,
    uint32_t want_channels,
    bool exact_rate_only,
    int64_t generation,
    LostCallback on_lost,
    NegotiatedFormat& out_negotiated,
    std::string& out_error) {
    close();
    negotiated_ = NegotiatedFormat{};

    AsioEngine* prev = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_active_engine_mutex);
        if (g_active_engine != nullptr && g_active_engine != this) {
            prev = g_active_engine;
            g_active_engine = nullptr;
        }
    }
    if (prev != nullptr) {
        prev->close();
    }
    {
        std::lock_guard<std::mutex> lock(g_active_engine_mutex);
        g_active_engine = this;
    }

    closing_.store(false, std::memory_order_relaxed);
    stop_requested_.store(false, std::memory_order_relaxed);
    stream_lost_.store(false, std::memory_order_relaxed);
    started_.store(false, std::memory_order_relaxed);
    paused_.store(false, std::memory_order_relaxed);
    frames_played_.store(0, std::memory_order_relaxed);
    callbacks_seen_.store(0, std::memory_order_relaxed);
    pending_start_ = false;
    pending_panel_ = false;

    impl_ = std::make_unique<Impl>();

    std::promise<bool> ready_promise;
    std::future<bool> ready_future = ready_promise.get_future();

    worker_ = std::thread(
        &AsioEngine::worker_main,
        this,
        device_id,
        hwnd_ptr,
        want_rate,
        want_channels,
        exact_rate_only,
        generation,
        std::move(on_lost),
        std::ref(ready_promise),
        std::ref(out_error));

    if (!ready_future.get()) {
        close();
    negotiated_ = NegotiatedFormat{};
        return false;
    }

    out_negotiated = negotiated_;
    open_.store(true, std::memory_order_release);
    return true;
}

void AsioEngine::worker_main(
    std::string device_id,
    uintptr_t hwnd_ptr,
    uint32_t want_rate,
    uint32_t want_channels,
    bool exact_rate_only,
    int64_t generation,
    LostCallback on_lost,
    std::promise<bool>& ready_promise,
    std::string& out_error) {
    ComStaScope com;
    if (!com.ready()) {
        out_error = format_hresult("ASIO COM STA initialization", com.hr);
        ready_promise.set_value(false);
        return;
    }

    struct CandidateTarget {
        CLSID clsid{};
        std::string canonical_id;
        std::string name;
    };
    std::vector<CandidateTarget> targets;

    std::string trimmed = device_id;
    constexpr const char* kAsioPrefix = "asio:";
    if (trimmed.rfind(kAsioPrefix, 0) == 0) {
        trimmed = trimmed.substr(std::strlen(kAsioPrefix));
    }

    if (trimmed.empty()) {
        const auto registered = list_asio_drivers();
        if (registered.empty()) {
            out_error = "No ASIO drivers are registered in HKLM\\SOFTWARE\\ASIO";
            ready_promise.set_value(false);
            return;
        }
        for (const auto& drv : registered) {
            CandidateTarget t;
            if (resolve_asio_driver(drv.id, t.clsid, t.canonical_id, t.name, out_error)) {
                targets.push_back(std::move(t));
            }
        }
    } else {
        CandidateTarget t;
        if (!resolve_asio_driver(device_id, t.clsid, t.canonical_id, t.name, out_error)) {
            ready_promise.set_value(false);
            return;
        }
        targets.push_back(std::move(t));
    }

    void* raw = nullptr;
    std::string canonical_id;
    std::string drv_name;
    int32_t out_channels = 0;
    std::string aggregate_error;

    for (const auto& target : targets) {
        void* candidate_raw = nullptr;
        HRESULT hr = CoCreateInstance(
            target.clsid, nullptr, CLSCTX_INPROC_SERVER, target.clsid, &candidate_raw);
        if (FAILED(hr) || candidate_raw == nullptr) {
            if (aggregate_error.empty()) aggregate_error = format_hresult("ASIO CoCreateInstance", hr);
            continue;
        }
        if (asio_vtbl(candidate_raw)->init(candidate_raw, owner_hwnd(hwnd_ptr)) == 0) {
            if (aggregate_error.empty()) aggregate_error = asio_error_string(candidate_raw, -1, "ASIO init");
            asio_vtbl(candidate_raw)->Release(candidate_raw);
            continue;
        }
        int32_t in_ch = 0;
        int32_t ch_out = 0;
        const int32_t ch_rc = asio_vtbl(candidate_raw)->getChannels(candidate_raw, &in_ch, &ch_out);
        if (!asio_ok(ch_rc) || ch_out <= 0) {
            if (aggregate_error.empty()) {
                aggregate_error = asio_ok(ch_rc)
                    ? "ASIO driver exposes zero output channels"
                    : asio_error_string(candidate_raw, ch_rc, "ASIO getChannels");
            }
            asio_vtbl(candidate_raw)->Release(candidate_raw);
            continue;
        }
        raw = candidate_raw;
        canonical_id = target.canonical_id;
        drv_name = target.name;
        out_channels = ch_out;
        break;
    }

    if (raw == nullptr) {
        out_error = aggregate_error.empty() ? "No usable ASIO driver found" : aggregate_error;
        ready_promise.set_value(false);
        return;
    }
    impl_->active_canonical_id = canonical_id;

    const uint32_t channels = std::clamp<uint32_t>(
        std::max<uint32_t>(1u, want_channels),
        1u,
        static_cast<uint32_t>(std::min<int32_t>(out_channels, 8)));

    const std::vector<uint32_t> rates = exact_rate_only
        ? std::vector<uint32_t>{want_rate}
        : fallback_rates(want_rate);

    bool rate_selected = false;
    uint32_t negotiated_rate = 0;
    auto try_select_rates = [&](bool require_can_sample_rate) {
        for (uint32_t r : rates) {
            if (require_can_sample_rate &&
                asio_vtbl(raw)->canSampleRate(raw, static_cast<double>(r)) != kAseOk) {
                continue;
            }
            const int32_t set_rc = asio_vtbl(raw)->setSampleRate(raw, static_cast<double>(r));
            if (!asio_ok(set_rc)) {
                continue;
            }
            double actual = static_cast<double>(r);
            if (asio_ok(asio_vtbl(raw)->getSampleRate(raw, &actual)) && actual > 0.0) {
                const uint32_t rounded = static_cast<uint32_t>(std::llround(actual));
                if (exact_rate_only && rounded != want_rate) {
                    char buf[128] = {};
                    std::snprintf(
                        buf, sizeof(buf),
                        "ASIO driver locked at %u Hz while current stream runs at %u Hz",
                        rounded, want_rate);
                    out_error = buf;
                    return false;
                }
                negotiated_rate = rounded;
                rate_selected = true;
                return true;
            }
        }
        return true;
    };

    if (!try_select_rates(true)) {
        asio_vtbl(raw)->Release(raw);
        ready_promise.set_value(false);
        return;
    }
    if (!rate_selected && !exact_rate_only) {
        // Fallback for wrappers/drivers returning ASE_NotPresent on canSampleRate.
        if (!try_select_rates(false)) {
            asio_vtbl(raw)->Release(raw);
            ready_promise.set_value(false);
            return;
        }
    }

    if (!rate_selected) {
        double current_sr = 0.0;
        if (!exact_rate_only && asio_ok(asio_vtbl(raw)->getSampleRate(raw, &current_sr)) && current_sr > 0.0) {
            negotiated_rate = static_cast<uint32_t>(std::llround(current_sr));
            rate_selected = true;
        } else {
            double locked_sr = 0.0;
            if (exact_rate_only && asio_ok(asio_vtbl(raw)->getSampleRate(raw, &locked_sr)) && locked_sr > 0.0) {
                char buf[128] = {};
                std::snprintf(
                    buf, sizeof(buf),
                    "ASIO driver requires %u Hz while current stream runs at %u Hz",
                    static_cast<uint32_t>(std::llround(locked_sr)), want_rate);
                out_error = buf;
            } else {
                out_error = "ASIO driver does not support the requested sample rate";
            }
            asio_vtbl(raw)->Release(raw);
            ready_promise.set_value(false);
            return;
        }
    }

    int32_t min_buf = 0;
    int32_t max_buf = 0;
    int32_t pref_buf = 0;
    int32_t gran = 0;
    int32_t rc = asio_vtbl(raw)->getBufferSize(raw, &min_buf, &max_buf, &pref_buf, &gran);
    if (!asio_ok(rc) || max_buf <= 0) {
        out_error = asio_error_string(raw, rc, "ASIO getBufferSize");
        asio_vtbl(raw)->Release(raw);
        ready_promise.set_value(false);
        return;
    }

    const auto buf_candidates = candidate_asio_buffer_sizes(min_buf, max_buf, pref_buf, gran);
    std::unique_ptr<CallbackData> cb_data;
    uint32_t buffer_size = 0;
    uint32_t target_frames = 0;
    int32_t last_buf_err = kAseOk;
    bool buffers_created = false;

    std::vector<SampleFormat> ch_formats(channels, SampleFormat::I32);
    for (uint32_t ch = 0; ch < channels; ++ch) {
        AsioChannelInfo ch_info{};
        ch_info.channel = static_cast<int32_t>(ch);
        ch_info.isInput = 0;
        rc = asio_vtbl(raw)->getChannelInfo(raw, &ch_info);
        if (!asio_ok(rc)) {
            out_error = asio_error_string(raw, rc, "ASIO getChannelInfo");
            asio_vtbl(raw)->Release(raw);
            ready_promise.set_value(false);
            return;
        }
        SampleFormat fmt = SampleFormat::I32;
        if (!map_asio_sample_type(ch_info.sampleType, fmt)) {
            char buf[96] = {};
            std::snprintf(buf, sizeof(buf), "Unsupported ASIO sample type (%d)", ch_info.sampleType);
            out_error = buf;
            asio_vtbl(raw)->Release(raw);
            ready_promise.set_value(false);
            return;
        }
        ch_formats[ch] = fmt;
    }

    for (int32_t candidate_buf : buf_candidates) {
        buffer_size = static_cast<uint32_t>(candidate_buf);
        cb_data = std::make_unique<CallbackData>();
        cb_data->channels = channels;
        cb_data->buffer_size = buffer_size;
        cb_data->generation = generation;
        cb_data->iasio_raw.store(raw, std::memory_order_release);
        cb_data->frames_played = &frames_played_;
        cb_data->callbacks_seen = &callbacks_seen_;
        cb_data->stream_lost = &stream_lost_;
        cb_data->on_lost = on_lost;
        cb_data->scratch.assign(static_cast<size_t>(buffer_size) * channels, 0.0f);
        cb_data->channel_formats = ch_formats;
        cb_data->buffer_infos.resize(channels);

        for (uint32_t ch = 0; ch < channels; ++ch) {
            cb_data->buffer_infos[ch].isInput = 0;
            cb_data->buffer_infos[ch].channelNum = static_cast<int32_t>(ch);
            cb_data->buffer_infos[ch].buffers[0] = nullptr;
            cb_data->buffer_infos[ch].buffers[1] = nullptr;
        }

        target_frames = ring_target_frames(negotiated_rate, buffer_size);
        target_samples_ = static_cast<size_t>(target_frames) * channels;
        const uint32_t prefill_frames = std::min<uint32_t>(
            target_frames, std::max<uint32_t>((negotiated_rate * 80u) / 1000u, buffer_size));
        prefill_samples_ = static_cast<size_t>(prefill_frames) * channels;
        cb_data->ring = std::make_unique<SampleRing>(target_samples_ * 2u);

        g_asio_slot.active.store(false, std::memory_order_release);
        g_asio_slot.data.store(cb_data.get(), std::memory_order_release);

        rc = asio_vtbl(raw)->createBuffers(
            raw,
            cb_data->buffer_infos.data(),
            static_cast<int32_t>(channels),
            static_cast<int32_t>(buffer_size),
            &g_asio_callbacks);
        if (asio_ok(rc)) {
            buffers_created = true;
            break;
        }
        last_buf_err = rc;
        g_asio_slot.data.store(nullptr, std::memory_order_release);
    }

    if (!buffers_created || cb_data == nullptr) {
        out_error = asio_error_string(raw, last_buf_err, "ASIO createBuffers");
        asio_vtbl(raw)->Release(raw);
        ready_promise.set_value(false);
        return;
    }

    NegotiatedFormat neg{};
    neg.mode = OutputMode::Asio;
    neg.device_id = canonical_id;
    neg.device_name = drv_name;
    neg.sample_rate = negotiated_rate;
    neg.channels = channels;
    neg.sample_format = cb_data->channel_formats[0];
    neg.valid_bits = format_valid_bits(neg.sample_format);
    neg.container_bytes = format_container_bytes(neg.sample_format);
    neg.is_float = format_is_float(neg.sample_format);
    neg.buffer_frames = buffer_size;
    neg.buffer_ms = std::max<uint32_t>(1u, (buffer_size * 1000u) / std::max<uint32_t>(1u, negotiated_rate));
    neg.ring_ms = std::max<uint32_t>(1u, (target_frames * 1000u) / std::max<uint32_t>(1u, negotiated_rate));
    negotiated_ = neg;

    impl_->callback_data = std::move(cb_data);
    ready_promise.set_value(true);

    bool driver_started = false;
    while (!stop_requested_.load(std::memory_order_acquire)) {
        pump_win32_messages();

        bool do_start = false;
        bool do_panel = false;
        {
            std::lock_guard<std::mutex> lock(cmd_mutex_);
            if (pending_start_ && !driver_started) {
                pending_start_ = false;
                do_start = true;
            }
            if (pending_panel_) {
                pending_panel_ = false;
                do_panel = true;
            }
        }

        if (do_panel) {
            const int32_t prc = asio_vtbl(raw)->controlPanel(raw);
            std::lock_guard<std::mutex> lock(cmd_mutex_);
            panel_ok_ = asio_ok(prc);
            panel_error_ = panel_ok_ ? std::string() : asio_error_string(raw, prc, "ASIO controlPanel");
            panel_done_ = true;
            cmd_cv_.notify_all();
        }

        if (do_start) {
            g_asio_slot.active.store(true, std::memory_order_release);
            const int32_t src = asio_vtbl(raw)->start(raw);
            if (!asio_ok(src)) {
                g_asio_slot.active.store(false, std::memory_order_release);
                fire_lost_once(impl_->callback_data.get(), asio_error_string(raw, src, "ASIO start"));
                break;
            }
            driver_started = true;
        }

        {
            std::unique_lock<std::mutex> lock(cmd_mutex_);
            cmd_cv_.wait_for(lock, std::chrono::milliseconds(20), [this, driver_started] {
                return stop_requested_.load(std::memory_order_acquire) ||
                       (pending_start_ && !driver_started) ||
                       pending_panel_;
            });
        }
    }

    // Mandatory shutdown order (reference.md 5.4) on the owning STA thread:
    // 1. active = false, iasio_raw = null
    // 2. asio->stop()
    // 3. Wait up to 250ms until in_callback == 0 while pumping Win32 messages
    // 4. asio->disposeBuffers()
    // 5. Clear static slot + release COM
    if (impl_->callback_data != nullptr) {
        impl_->callback_data->closing.store(true, std::memory_order_release);
        impl_->callback_data->iasio_raw.store(nullptr, std::memory_order_release);
    }
    g_asio_slot.active.store(false, std::memory_order_release);

    if (driver_started) {
        asio_vtbl(raw)->stop(raw);
    }

    const auto wait_deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(250);
    while (g_asio_slot.in_callback.load(std::memory_order_acquire) > 0 &&
           std::chrono::steady_clock::now() < wait_deadline) {
        pump_win32_messages();
        Sleep(5);
    }

    asio_vtbl(raw)->disposeBuffers(raw);
    g_asio_slot.data.store(nullptr, std::memory_order_release);
    impl_->callback_data.reset();
    asio_vtbl(raw)->Release(raw);

    {
        std::lock_guard<std::mutex> lock(cmd_mutex_);
        if (!panel_done_) {
            panel_ok_ = false;
            panel_error_ = "ASIO stream closed";
            panel_done_ = true;
        }
    }
    cmd_cv_.notify_all();
}

bool AsioEngine::start() {
    if (!open_.load(std::memory_order_acquire)) return false;
    bool expected = false;
    if (started_.compare_exchange_strong(expected, true, std::memory_order_acq_rel)) {
        std::lock_guard<std::mutex> lock(cmd_mutex_);
        pending_start_ = true;
        cmd_cv_.notify_all();
    }
    return true;
}

size_t AsioEngine::push_pcm(const float* samples, size_t count) {
    if (!open_.load(std::memory_order_acquire) ||
        stream_lost_.load(std::memory_order_acquire) ||
        impl_ == nullptr ||
        impl_->callback_data == nullptr ||
        impl_->callback_data->ring == nullptr ||
        samples == nullptr ||
        count == 0) {
        return 0;
    }

    SampleRing* ring = impl_->callback_data->ring.get();
    size_t offset = 0;
    while (offset < count &&
           !closing_.load(std::memory_order_acquire) &&
           !stop_requested_.load(std::memory_order_acquire) &&
           !stream_lost_.load(std::memory_order_acquire) &&
           !impl_->callback_data->closing.load(std::memory_order_acquire)) {
        const size_t pushed = ring->push(samples + offset, count - offset);
        offset += pushed;

        if (!started_.load(std::memory_order_acquire) &&
            !paused_.load(std::memory_order_acquire) &&
            ring->readable() >= prefill_samples_) {
            start();
        }

        if (offset < count) {
            Sleep(2);
        }
    }
    return offset;
}

void AsioEngine::set_gain(float gain) noexcept {
    const float clamped = std::clamp(gain, 0.0f, 1.0f);
    gain_.store(clamped, std::memory_order_relaxed);
    if (impl_ != nullptr && impl_->callback_data != nullptr) {
        impl_->callback_data->gain.store(clamped, std::memory_order_relaxed);
    }
}

uint64_t AsioEngine::frames_played() const noexcept {
    return frames_played_.load(std::memory_order_relaxed);
}

uint32_t AsioEngine::callbacks_seen() const noexcept {
    return callbacks_seen_.load(std::memory_order_relaxed);
}

void AsioEngine::pause() noexcept {
    paused_.store(true, std::memory_order_release);
    if (impl_ != nullptr && impl_->callback_data != nullptr) {
        impl_->callback_data->paused.store(true, std::memory_order_release);
    }
}

void AsioEngine::resume() noexcept {
    paused_.store(false, std::memory_order_release);
    if (impl_ != nullptr && impl_->callback_data != nullptr) {
        impl_->callback_data->paused.store(false, std::memory_order_release);
        if (!started_.load(std::memory_order_acquire) &&
            impl_->callback_data->ring != nullptr &&
            impl_->callback_data->ring->readable() > 0) {
            start();
        }
    }
}

void AsioEngine::flush() {
    if (!open_.load(std::memory_order_acquire) ||
        impl_ == nullptr ||
        impl_->callback_data == nullptr ||
        impl_->callback_data->ring == nullptr) {
        return;
    }

    if (!started_.load(std::memory_order_acquire)) {
        impl_->callback_data->ring->reset_when_stopped();
        return;
    }

    impl_->callback_data->flush_requested.store(true, std::memory_order_release);
    const uint32_t max_wait_ms = std::max<uint32_t>(negotiated_.buffer_ms * 2u + 30u, 80u);
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(max_wait_ms);
    while (!closing_.load(std::memory_order_acquire) &&
           impl_->callback_data->flush_requested.load(std::memory_order_acquire) &&
           std::chrono::steady_clock::now() < deadline) {
        Sleep(2);
    }
}

void AsioEngine::drain() {
    if (!open_.load(std::memory_order_acquire) ||
        impl_ == nullptr ||
        impl_->callback_data == nullptr ||
        impl_->callback_data->ring == nullptr) {
        return;
    }

    if (!started_.load(std::memory_order_acquire) && impl_->callback_data->ring->readable() > 0) {
        paused_.store(false, std::memory_order_release);
        impl_->callback_data->paused.store(false, std::memory_order_release);
        start();
    }

    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(5);
    while (!closing_.load(std::memory_order_acquire) &&
           !stream_lost_.load(std::memory_order_acquire) &&
           !impl_->callback_data->closing.load(std::memory_order_acquire) &&
           impl_->callback_data->ring->readable() > 0 &&
           std::chrono::steady_clock::now() < deadline) {
        Sleep(2);
    }
    if (!closing_.load(std::memory_order_acquire) &&
        !stream_lost_.load(std::memory_order_acquire) &&
        negotiated_.buffer_ms > 0) {
        Sleep(std::min<DWORD>(negotiated_.buffer_ms, 100));
    }
}

bool AsioEngine::open_panel_if_active(const std::string& device_id, bool& out_matched, std::string& out_error) {
    out_matched = false;
    if (!open_.load(std::memory_order_acquire) || impl_ == nullptr) {
        return false;
    }

    CLSID clsid{};
    std::string canonical_id;
    std::string name;
    if (!resolve_asio_driver(device_id, clsid, canonical_id, name, out_error)) {
        return false;
    }

    if (ascii_lower(canonical_id) != ascii_lower(impl_->active_canonical_id)) {
        return false;
    }

    out_matched = true;
    std::unique_lock<std::mutex> lock(cmd_mutex_);
    panel_done_ = false;
    panel_ok_ = false;
    panel_error_.clear();
    pending_panel_ = true;
    cmd_cv_.notify_all();
    cmd_cv_.wait(lock, [this] {
        return panel_done_ || closing_.load(std::memory_order_acquire);
    });
    if (!panel_ok_) {
        out_error = panel_error_.empty() ? "Failed to open ASIO control panel" : panel_error_;
    }
    return panel_ok_;
}

void AsioEngine::close() {
    closing_.store(true, std::memory_order_release);
    stop_requested_.store(true, std::memory_order_release);
    open_.store(false, std::memory_order_release);

    if (impl_ != nullptr && impl_->callback_data != nullptr) {
        impl_->callback_data->closing.store(true, std::memory_order_release);
    }

    cmd_cv_.notify_all();
    if (worker_.joinable()) {
        worker_.join();
    }

    {
        std::lock_guard<std::mutex> lock(g_active_engine_mutex);
        if (g_active_engine == this) {
            g_active_engine = nullptr;
        }
    }

    impl_.reset();
    started_.store(false, std::memory_order_relaxed);
    paused_.store(false, std::memory_order_relaxed);
}

}  // namespace bitchord::audio
