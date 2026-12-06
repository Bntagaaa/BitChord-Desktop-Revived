#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#endif

#include "wasapi_exclusive.hpp"
#include "win_utf.hpp"

#include <audioclient.h>
#include <avrt.h>
#include <functiondiscoverykeys_devpkey.h>
#include <ksmedia.h>
#include <mmdeviceapi.h>
#include <propvarutil.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <future>
#include <vector>

#ifndef AUDCLNT_E_DEVICE_INVALIDATED
#define AUDCLNT_E_DEVICE_INVALIDATED static_cast<HRESULT>(0x88890004L)
#endif
#ifndef AUDCLNT_E_BUFFER_TOO_LARGE
#define AUDCLNT_E_BUFFER_TOO_LARGE static_cast<HRESULT>(0x88890006L)
#endif
#ifndef AUDCLNT_E_DEVICE_IN_USE
#define AUDCLNT_E_DEVICE_IN_USE static_cast<HRESULT>(0x8889000AL)
#endif
#ifndef AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED
#define AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED static_cast<HRESULT>(0x8889000EL)
#endif
#ifndef AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED
#define AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED static_cast<HRESULT>(0x88890019L)
#endif

namespace bitchord::audio {

namespace {

static const GUID kSubFormatPcm = {
    0x00000001u, 0x0000u, 0x0010u, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}};
static const GUID kSubFormatIeeeFloat = {
    0x00000003u, 0x0000u, 0x0010u, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}};

class ComMtaScope {
public:
    ComMtaScope() : hr_(CoInitializeEx(nullptr, COINIT_MULTITHREADED)) {}
    ~ComMtaScope() {
        if (hr_ == S_OK || hr_ == S_FALSE) {
            CoUninitialize();
        }
    }
    bool ready() const noexcept { return SUCCEEDED(hr_) || hr_ == RPC_E_CHANGED_MODE; }
    HRESULT result() const noexcept { return hr_; }

private:
    HRESULT hr_;
};

template <typename T>
void safe_release(T*& ptr) {
    if (ptr != nullptr) {
        ptr->Release();
        ptr = nullptr;
    }
}

std::string get_endpoint_id(IMMDevice* device) {
    if (device == nullptr) return {};
    LPWSTR id = nullptr;
    std::string result;
    if (SUCCEEDED(device->GetId(&id)) && id != nullptr) {
        result = wide_to_utf8_win(id);
        CoTaskMemFree(id);
    }
    return result;
}

std::string get_friendly_name(IMMDevice* device) {
    if (device == nullptr) return {};
    IPropertyStore* store = nullptr;
    if (FAILED(device->OpenPropertyStore(STGM_READ, &store)) || store == nullptr) return {};
    PROPVARIANT var;
    PropVariantInit(&var);
    std::string name;
    if (SUCCEEDED(store->GetValue(PKEY_Device_FriendlyName, &var)) &&
        var.vt == VT_LPWSTR && var.pwszVal != nullptr) {
        name = wide_to_utf8_win(var.pwszVal);
    }
    PropVariantClear(&var);
    store->Release();
    return name;
}

bool is_device_active(IMMDevice* device) {
    if (device == nullptr) return false;
    DWORD state = 0;
    return SUCCEEDED(device->GetState(&state)) && state == DEVICE_STATE_ACTIVE;
}

std::wstring strip_wasapi_prefix(const std::string& id) {
    constexpr const char* kPrefix = "wasapi:";
    if (id.rfind(kPrefix, 0) == 0) {
        return utf8_to_wide_win(id.substr(7));
    }
    return utf8_to_wide_win(id);
}

IMMDevice* resolve_render_device(
    IMMDeviceEnumerator* enumerator,
    const std::string& device_id,
    std::string& out_error) {
    if (enumerator == nullptr) return nullptr;
    IMMDevice* device = nullptr;
    if (!device_id.empty()) {
        const std::wstring raw = strip_wasapi_prefix(device_id);
        if (!raw.empty()) {
            HRESULT hr = enumerator->GetDevice(raw.c_str(), &device);
            if (SUCCEEDED(hr) && device != nullptr && is_device_active(device)) {
                return device;
            }
            safe_release(device);
            out_error = "the selected WASAPI audio device is unavailable";
            return nullptr;
        }
    }
    const HRESULT hr = enumerator->GetDefaultAudioEndpoint(eRender, eMultimedia, &device);
    if (FAILED(hr) || device == nullptr) {
        safe_release(device);
        out_error = format_hresult("No default WASAPI render endpoint", hr);
        return nullptr;
    }
    return device;
}

DWORD channel_mask_for(uint32_t channels) noexcept {
    switch (channels) {
        case 1: return 0x0004u;
        case 2: return 0x0003u;
        case 4: return 0x0033u;
        case 6: return 0x003Fu;
        case 8: return 0x063Fu;
        default: return (channels < 32) ? ((1u << channels) - 1u) : 0x0003u;
    }
}

struct FormatSpec {
    SampleFormat sample_format;
    bool extensible;
    WORD bits_per_sample;
    WORD valid_bits;
    bool is_float;
};

std::vector<FormatSpec> candidate_formats(uint32_t want_bits, uint32_t channels) {
    const FormatSpec i16_ext{SampleFormat::I16, true, 16, 16, false};
    const FormatSpec i16_pcm{SampleFormat::I16, false, 16, 16, false};
    const FormatSpec i24_in_32{SampleFormat::I24In32, true, 32, 24, false};
    const FormatSpec i24_packed{SampleFormat::I24, true, 24, 24, false};
    const FormatSpec i32_ext{SampleFormat::I32, true, 32, 32, false};
    const FormatSpec i32_pcm{SampleFormat::I32, false, 32, 32, false};
    const FormatSpec f32_ext{SampleFormat::F32, true, 32, 32, true};
    const FormatSpec f32_pcm{SampleFormat::F32, false, 32, 32, true};

    std::vector<FormatSpec> raw;
    if (want_bits == 16) {
        raw = {i16_ext, i16_pcm, i24_in_32, i24_packed, i32_ext, i32_pcm, f32_ext, f32_pcm};
    } else if (want_bits == 24) {
        raw = {i24_in_32, i24_packed, i32_ext, i32_pcm, f32_ext, f32_pcm, i16_ext, i16_pcm};
    } else {
        raw = {f32_ext, f32_pcm, i32_ext, i32_pcm, i24_in_32, i24_packed, i16_ext, i16_pcm};
    }

    if (channels > 2) {
        std::vector<FormatSpec> filtered;
        for (const auto& f : raw) {
            if (f.extensible) filtered.push_back(f);
        }
        return filtered;
    }
    return raw;
}

void build_wave_format(
    const FormatSpec& spec,
    uint32_t sample_rate,
    uint32_t channels,
    WAVEFORMATEXTENSIBLE& out) noexcept {
    std::memset(&out, 0, sizeof(out));
    const WORD block_align = static_cast<WORD>(channels * (spec.bits_per_sample / 8u));
    const DWORD avg_bytes = static_cast<DWORD>(sample_rate) * block_align;

    out.Format.nChannels = static_cast<WORD>(channels);
    out.Format.nSamplesPerSec = static_cast<DWORD>(sample_rate);
    out.Format.nAvgBytesPerSec = avg_bytes;
    out.Format.nBlockAlign = block_align;
    out.Format.wBitsPerSample = spec.bits_per_sample;

    if (spec.extensible) {
        out.Format.wFormatTag = WAVE_FORMAT_EXTENSIBLE;
        out.Format.cbSize = 22;
        out.Samples.wValidBitsPerSample = spec.valid_bits;
        out.dwChannelMask = channel_mask_for(channels);
        out.SubFormat = spec.is_float ? kSubFormatIeeeFloat : kSubFormatPcm;
    } else {
        out.Format.wFormatTag = spec.is_float ? WAVE_FORMAT_IEEE_FLOAT : WAVE_FORMAT_PCM;
        out.Format.cbSize = 0;
    }
}

std::string describe_wasapi_hresult(HRESULT hr) {
    if (hr == AUDCLNT_E_DEVICE_INVALIDATED) return "the audio device was disconnected";
    if (hr == AUDCLNT_E_DEVICE_IN_USE) return "the audio device is in use by another application";
    if (hr == AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED) {
        return "exclusive mode is disabled for this device in Windows Sound settings";
    }
    return format_hresult("WASAPI Exclusive Initialize", hr);
}

bool negotiate_exclusive_client(
    IMMDevice* device,
    uint32_t want_rate,
    uint32_t want_channels,
    uint32_t want_bits,
    bool exact_rate_only,
    IAudioClient*& out_client,
    NegotiatedFormat& out_negotiated,
    std::string& out_error) {
    out_client = nullptr;

    IAudioClient* probe_client = nullptr;
    HRESULT hr = device->Activate(__uuidof(IAudioClient), CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&probe_client));
    if (FAILED(hr) || probe_client == nullptr) {
        out_error = format_hresult("Activating WASAPI audio client", hr);
        return false;
    }

    REFERENCE_TIME default_period = 100000;
    REFERENCE_TIME min_period = 100000;
    if (FAILED(probe_client->GetDevicePeriod(&default_period, &min_period))) {
        default_period = 100000;
        min_period = 100000;
    }

    const std::vector<uint32_t> rates = exact_rate_only
        ? std::vector<uint32_t>{std::max<uint32_t>(want_rate, 8000u)}
        : fallback_rates(want_rate);
    const std::vector<uint32_t> ch_list = candidate_channels(want_channels);
    const std::vector<int64_t> periods = candidate_periods(default_period, min_period);

    HRESULT last_hr = E_FAIL;
    bool fatal_device_error = false;
    std::string fatal_message;

    for (uint32_t ch : ch_list) {
        const auto formats = candidate_formats(want_bits, ch);
        for (uint32_t rate : rates) {
            for (const auto& fmt : formats) {
                if (probe_client == nullptr) {
                    hr = device->Activate(
                        __uuidof(IAudioClient), CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&probe_client));
                    if (FAILED(hr) || probe_client == nullptr) {
                        probe_client = nullptr;
                        fatal_device_error = true;
                        fatal_message = format_hresult("Re-activating WASAPI client", hr);
                        break;
                    }
                }
                WAVEFORMATEXTENSIBLE wf{};
                build_wave_format(fmt, rate, ch, wf);
                const WAVEFORMATEX* wf_ptr = reinterpret_cast<const WAVEFORMATEX*>(&wf);

                const HRESULT support_hr = probe_client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, wf_ptr, nullptr);
                if (support_hr != S_OK) {
                    last_hr = support_hr;
                    if (support_hr == AUDCLNT_E_DEVICE_INVALIDATED ||
                        support_hr == AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED) {
                        fatal_device_error = true;
                        fatal_message = describe_wasapi_hresult(support_hr);
                        break;
                    }
                    continue;
                }

                for (int64_t period : periods) {
                    for (int in_use_retry = 0; in_use_retry < 4; ++in_use_retry) {
                        if (probe_client == nullptr) {
                            hr = device->Activate(
                                __uuidof(IAudioClient), CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&probe_client));
                            if (FAILED(hr) || probe_client == nullptr) {
                                probe_client = nullptr;
                                fatal_device_error = true;
                                fatal_message = format_hresult("Re-activating WASAPI client", hr);
                                break;
                            }
                        }

                        const REFERENCE_TIME rt = static_cast<REFERENCE_TIME>(period);
                        hr = probe_client->Initialize(
                            AUDCLNT_SHAREMODE_EXCLUSIVE,
                            AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                            rt,
                            rt,
                            wf_ptr,
                            nullptr);

                        if (hr == AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED) {
                            UINT32 aligned_frames = 0;
                            const HRESULT size_hr = probe_client->GetBufferSize(&aligned_frames);
                            safe_release(probe_client);
                            if (SUCCEEDED(size_hr) && aligned_frames > 0) {
                                hr = device->Activate(
                                    __uuidof(IAudioClient), CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&probe_client));
                                if (SUCCEEDED(hr) && probe_client != nullptr) {
                                    const REFERENCE_TIME aligned_period = static_cast<REFERENCE_TIME>(
                                        std::llround(10000000.0 * static_cast<double>(aligned_frames) / rate));
                                    hr = probe_client->Initialize(
                                        AUDCLNT_SHAREMODE_EXCLUSIVE,
                                        AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                                        aligned_period,
                                        aligned_period,
                                        wf_ptr,
                                        nullptr);
                                }
                            }
                        }

                        if (SUCCEEDED(hr)) {
                            out_client = probe_client;
                            probe_client = nullptr;
                            out_negotiated.mode = OutputMode::WasapiExclusive;
                            out_negotiated.sample_rate = rate;
                            out_negotiated.channels = ch;
                            out_negotiated.sample_format = fmt.sample_format;
                            out_negotiated.valid_bits = fmt.valid_bits;
                            out_negotiated.container_bytes = format_container_bytes(fmt.sample_format);
                            out_negotiated.is_float = fmt.is_float;
                            return true;
                        }

                        last_hr = hr;
                        safe_release(probe_client);

                        if (hr == AUDCLNT_E_DEVICE_IN_USE) {
                            Sleep(25);
                            continue;
                        }
                        if (hr == AUDCLNT_E_DEVICE_INVALIDATED ||
                            hr == AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED) {
                            fatal_device_error = true;
                            fatal_message = describe_wasapi_hresult(hr);
                        }
                        break;
                    }
                    if (fatal_device_error) break;
                }
                if (fatal_device_error) break;
            }
            if (fatal_device_error) break;
        }
        if (fatal_device_error) break;
    }

    safe_release(probe_client);
    out_error = fatal_device_error ? fatal_message : describe_wasapi_hresult(last_hr);
    return false;
}

}  // namespace

std::vector<AudioDeviceInfo> list_wasapi_devices() {
    std::vector<AudioDeviceInfo> out;
    ComMtaScope com;
    if (!com.ready()) return out;

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(
        __uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL,
        __uuidof(IMMDeviceEnumerator), reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || enumerator == nullptr) return out;

    IMMDeviceCollection* collection = nullptr;
    if (SUCCEEDED(enumerator->EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE, &collection)) &&
        collection != nullptr) {
        UINT count = 0;
        collection->GetCount(&count);
        for (UINT i = 0; i < count; ++i) {
            IMMDevice* device = nullptr;
            if (FAILED(collection->Item(i, &device)) || device == nullptr) continue;
            const std::string raw_id = get_endpoint_id(device);
            std::string name = get_friendly_name(device);
            if (!raw_id.empty()) {
                out.push_back(AudioDeviceInfo{"wasapi:" + raw_id, name.empty() ? raw_id : name});
            }
            device->Release();
        }
        collection->Release();
    }
    enumerator->Release();
    return out;
}

std::string default_wasapi_device_id() {
    ComMtaScope com;
    if (!com.ready()) return {};

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(
        __uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL,
        __uuidof(IMMDeviceEnumerator), reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || enumerator == nullptr) return {};

    IMMDevice* device = nullptr;
    std::string out;
    if (SUCCEEDED(enumerator->GetDefaultAudioEndpoint(eRender, eMultimedia, &device)) && device != nullptr) {
        const std::string raw = get_endpoint_id(device);
        if (!raw.empty()) {
            out = "wasapi:" + raw;
        }
        device->Release();
    }
    enumerator->Release();
    return out;
}

WasapiProbeReport probe_wasapi_exclusive_padding(const std::string& device_id, uint32_t want_rate, uint32_t want_bits) {
    WasapiProbeReport report;
    ComMtaScope com;
    if (!com.ready()) {
        report.error = format_hresult("COM initialization", com.result());
        return report;
    }

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(
        __uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL,
        __uuidof(IMMDeviceEnumerator), reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || enumerator == nullptr) {
        report.error = format_hresult("MMDeviceEnumerator", hr);
        return report;
    }

    std::string err;
    IMMDevice* device = resolve_render_device(enumerator, device_id, err);
    if (device == nullptr) {
        enumerator->Release();
        report.error = err;
        return report;
    }
    report.device_name = get_friendly_name(device);

    IAudioClient* period_client = nullptr;
    if (SUCCEEDED(device->Activate(__uuidof(IAudioClient), CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&period_client))) &&
        period_client != nullptr) {
        REFERENCE_TIME def_p = 0;
        REFERENCE_TIME min_p = 0;
        period_client->GetDevicePeriod(&def_p, &min_p);
        report.default_period_100ns = def_p;
        report.min_period_100ns = min_p;
        period_client->Release();
    }

    IAudioClient* client = nullptr;
    NegotiatedFormat neg{};
    if (!negotiate_exclusive_client(device, want_rate, 2, want_bits, false, client, neg, err)) {
        device->Release();
        enumerator->Release();
        report.error = err;
        return report;
    }

    report.sample_rate = neg.sample_rate;
    report.channels = neg.channels;
    report.format_label = format_label(neg.sample_format);

    HANDLE audio_event = CreateEventW(nullptr, FALSE, FALSE, nullptr);
    IAudioRenderClient* render = nullptr;
    UINT32 buffer_frames = 0;
    if (audio_event == nullptr ||
        FAILED(hr = client->SetEventHandle(audio_event)) ||
        FAILED(hr = client->GetBufferSize(&buffer_frames)) ||
        FAILED(hr = client->GetService(__uuidof(IAudioRenderClient), reinterpret_cast<void**>(&render))) ||
        render == nullptr) {
        if (audio_event != nullptr) CloseHandle(audio_event);
        safe_release(render);
        safe_release(client);
        device->Release();
        enumerator->Release();
        report.error = format_hresult("WASAPI probe setup", hr);
        return report;
    }
    report.buffer_frames = buffer_frames;

    BYTE* silent = nullptr;
    if (SUCCEEDED(render->GetBuffer(buffer_frames, &silent))) {
        render->ReleaseBuffer(buffer_frames, AUDCLNT_BUFFERFLAGS_SILENT);
    }

    if (FAILED(hr = client->Start())) {
        CloseHandle(audio_event);
        render->Release();
        client->Release();
        device->Release();
        enumerator->Release();
        report.error = format_hresult("WASAPI probe Start", hr);
        return report;
    }

    for (uint32_t cycle = 0; cycle < 25; ++cycle) {
        const DWORD wait_res = WaitForSingleObject(audio_event, 200);
        if (wait_res != WAIT_OBJECT_0) break;
        report.cycles_run++;

        UINT32 padding = 0;
        if (SUCCEEDED(client->GetCurrentPadding(&padding)) && padding == buffer_frames) {
            report.padding_eq_buffer_count++;
        }

        BYTE* data = nullptr;
        const HRESULT buf_hr = render->GetBuffer(buffer_frames, &data);
        if (buf_hr == AUDCLNT_E_BUFFER_TOO_LARGE) {
            continue;
        }
        if (FAILED(buf_hr) || data == nullptr) {
            report.get_buffer_errors++;
            continue;
        }
        render->ReleaseBuffer(buffer_frames, AUDCLNT_BUFFERFLAGS_SILENT);
    }

    client->Stop();
    CloseHandle(audio_event);
    render->Release();
    client->Release();
    device->Release();
    enumerator->Release();
    report.ok = report.cycles_run > 0 && report.get_buffer_errors == 0;
    return report;
}

WasapiExclusiveEngine::~WasapiExclusiveEngine() {
    close();
    negotiated_ = NegotiatedFormat{};
}

bool WasapiExclusiveEngine::prepare(
    const std::string& device_id,
    uint32_t want_rate,
    uint32_t want_channels,
    uint32_t want_bits,
    bool exact_rate_only,
    int64_t generation,
    LostCallback on_lost,
    NegotiatedFormat& out_negotiated,
    std::string& out_error) {
    close();
    negotiated_ = NegotiatedFormat{};

    closing_.store(false, std::memory_order_relaxed);
    stop_requested_.store(false, std::memory_order_relaxed);
    stream_lost_.store(false, std::memory_order_relaxed);
    started_.store(false, std::memory_order_relaxed);
    paused_.store(false, std::memory_order_relaxed);
    frames_played_.store(0, std::memory_order_relaxed);
    flush_requested_.store(false, std::memory_order_relaxed);

    start_event_ = CreateEventW(nullptr, TRUE, FALSE, nullptr);
    stop_event_ = CreateEventW(nullptr, TRUE, FALSE, nullptr);
    if (start_event_ == nullptr || stop_event_ == nullptr) {
        out_error = "failed to create WASAPI synchronization events";
        close();
    negotiated_ = NegotiatedFormat{};
        return false;
    }

    std::promise<bool> ready_promise;
    std::future<bool> ready_future = ready_promise.get_future();

    worker_ = std::thread(
        &WasapiExclusiveEngine::worker_main,
        this,
        device_id,
        want_rate,
        want_channels,
        want_bits,
        exact_rate_only,
        generation,
        std::move(on_lost),
        std::ref(ready_promise),
        std::ref(out_error));

    const bool ok = ready_future.get();
    if (!ok) {
        close();
    negotiated_ = NegotiatedFormat{};
        return false;
    }

    out_negotiated = negotiated_;
    open_.store(true, std::memory_order_release);
    return true;
}

void WasapiExclusiveEngine::worker_main(
    std::string device_id,
    uint32_t want_rate,
    uint32_t want_channels,
    uint32_t want_bits,
    bool exact_rate_only,
    int64_t generation,
    LostCallback on_lost,
    std::promise<bool>& ready_promise,
    std::string& out_error) {
    ComMtaScope com;
    if (!com.ready()) {
        out_error = format_hresult("WASAPI COM initialization", com.result());
        ready_promise.set_value(false);
        return;
    }

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(
        __uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL,
        __uuidof(IMMDeviceEnumerator), reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || enumerator == nullptr) {
        out_error = format_hresult("MMDeviceEnumerator", hr);
        ready_promise.set_value(false);
        return;
    }

    IMMDevice* device = resolve_render_device(enumerator, device_id, out_error);
    if (device == nullptr) {
        enumerator->Release();
        ready_promise.set_value(false);
        return;
    }

    IAudioClient* client = nullptr;
    NegotiatedFormat neg{};
    if (!negotiate_exclusive_client(device, want_rate, want_channels, want_bits, exact_rate_only, client, neg, out_error)) {
        // USB Audio 2.0 endpoints can briefly report UNSUPPORTED_FORMAT/IN_USE right after a prior exclusive close.
        Sleep(45);
        out_error.clear();
        neg = NegotiatedFormat{};
        if (!negotiate_exclusive_client(device, want_rate, want_channels, want_bits, exact_rate_only, client, neg, out_error)) {
            device->Release();
            enumerator->Release();
            ready_promise.set_value(false);
            return;
        }
    }

    neg.device_id = "wasapi:" + get_endpoint_id(device);
    neg.device_name = get_friendly_name(device);
    if (neg.device_name.empty()) neg.device_name = neg.device_id;

    HANDLE audio_event = CreateEventW(nullptr, FALSE, FALSE, nullptr);
    IAudioRenderClient* render = nullptr;
    UINT32 buffer_frames = 0;

    if (audio_event == nullptr ||
        FAILED(hr = client->SetEventHandle(audio_event)) ||
        FAILED(hr = client->GetBufferSize(&buffer_frames)) ||
        FAILED(hr = client->GetService(__uuidof(IAudioRenderClient), reinterpret_cast<void**>(&render))) ||
        render == nullptr) {
        out_error = format_hresult("Configuring WASAPI Exclusive stream", hr);
        if (audio_event != nullptr) CloseHandle(audio_event);
        safe_release(render);
        safe_release(client);
        device->Release();
        enumerator->Release();
        ready_promise.set_value(false);
        return;
    }

    // Pre-fill 1 silent period as required by WASAPI event-driven exclusive mode.
    BYTE* prefill_buf = nullptr;
    hr = render->GetBuffer(buffer_frames, &prefill_buf);
    if (SUCCEEDED(hr)) {
        render->ReleaseBuffer(buffer_frames, AUDCLNT_BUFFERFLAGS_SILENT);
    }

    const uint32_t target_frames = ring_target_frames(neg.sample_rate, buffer_frames);
    target_samples_ = static_cast<size_t>(target_frames) * neg.channels;
    const uint32_t prefill_frames = std::min<uint32_t>(
        target_frames, std::max<uint32_t>((neg.sample_rate * 80u) / 1000u, buffer_frames));
    prefill_samples_ = static_cast<size_t>(prefill_frames) * neg.channels;

    ring_ = std::make_unique<SampleRing>(target_samples_ * 2u);

    neg.buffer_frames = buffer_frames;
    neg.buffer_ms = std::max<uint32_t>(1u, (buffer_frames * 1000u) / std::max<uint32_t>(1u, neg.sample_rate));
    neg.ring_ms = std::max<uint32_t>(1u, (target_frames * 1000u) / std::max<uint32_t>(1u, neg.sample_rate));
    negotiated_ = neg;

    ready_promise.set_value(true);

    // Wait for start_event_ or stop_event_
    HANDLE wait_start[2] = {start_event_, stop_event_};
    const DWORD wait_start_res = WaitForMultipleObjectsEx(2, wait_start, FALSE, INFINITE, FALSE);
    if (wait_start_res != WAIT_OBJECT_0 || stop_requested_.load(std::memory_order_acquire)) {
        CloseHandle(audio_event);
        render->Release();
        client->Release();
        device->Release();
        enumerator->Release();
        return;
    }

    if (FAILED(hr = client->Start())) {
        CloseHandle(audio_event);
        render->Release();
        client->Release();
        device->Release();
        enumerator->Release();
        stream_lost_.store(true, std::memory_order_release);
        if (on_lost && !closing_.load(std::memory_order_acquire)) {
            on_lost(generation, format_hresult("Starting WASAPI Exclusive stream", hr));
        }
        return;
    }

    DWORD mmcss_task_index = 0;
    HANDLE mmcss_handle = AvSetMmThreadCharacteristicsW(L"Pro Audio", &mmcss_task_index);
    SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_TIME_CRITICAL);

    const size_t period_samples = static_cast<size_t>(buffer_frames) * neg.channels;
    std::vector<float> scratch(period_samples, 0.0f);
    HANDLE loop_events[2] = {audio_event, stop_event_};

    while (!stop_requested_.load(std::memory_order_acquire)) {
        const DWORD wait_res = WaitForMultipleObjectsEx(2, loop_events, FALSE, 200, FALSE);
        if (wait_res == WAIT_OBJECT_0 + 1 || stop_requested_.load(std::memory_order_acquire)) {
            break;
        }
        if (wait_res != WAIT_OBJECT_0) {
            // Timeout: verify device is still alive if silent
            continue;
        }

        if (flush_requested_.load(std::memory_order_acquire)) {
            ring_->consumer_discard_all();
            {
                std::lock_guard<std::mutex> lock(flush_mutex_);
                flush_requested_.store(false, std::memory_order_release);
            }
            flush_cv_.notify_all();
        }

        // CRITICAL: Never call client->GetCurrentPadding() in event-driven WASAPI Exclusive mode.
        // USB DAC audio drivers frequently report padding == buffer_frames on wakeups even while ready for the next period.
        BYTE* target = nullptr;
        hr = render->GetBuffer(buffer_frames, &target);
        if (hr == AUDCLNT_E_BUFFER_TOO_LARGE) {
            continue;
        }
        if (hr == AUDCLNT_E_DEVICE_INVALIDATED || FAILED(hr) || target == nullptr) {
            stream_lost_.store(true, std::memory_order_release);
            if (on_lost && !closing_.load(std::memory_order_acquire)) {
                const std::string reason = (hr == AUDCLNT_E_DEVICE_INVALIDATED)
                    ? "the audio device was disconnected"
                    : format_hresult("WASAPI Exclusive GetBuffer", hr);
                on_lost(generation, reason);
            }
            break;
        }

        if (paused_.load(std::memory_order_acquire)) {
            std::memset(target, 0, period_samples * neg.container_bytes);
            hr = render->ReleaseBuffer(buffer_frames, AUDCLNT_BUFFERFLAGS_SILENT);
        } else {
            const size_t popped = ring_->pop_or_zero(scratch.data(), period_samples);
            write_interleaved(
                scratch.data(),
                target,
                period_samples,
                gain_.load(std::memory_order_relaxed),
                neg.sample_format);
            hr = render->ReleaseBuffer(buffer_frames, 0);
            if (SUCCEEDED(hr) && popped > 0) {
                frames_played_.fetch_add(popped / neg.channels, std::memory_order_relaxed);
            }
        }

        if (hr == AUDCLNT_E_DEVICE_INVALIDATED || FAILED(hr)) {
            stream_lost_.store(true, std::memory_order_release);
            if (on_lost && !closing_.load(std::memory_order_acquire)) {
                const std::string reason = (hr == AUDCLNT_E_DEVICE_INVALIDATED)
                    ? "the audio device was disconnected"
                    : format_hresult("WASAPI Exclusive ReleaseBuffer", hr);
                on_lost(generation, reason);
            }
            break;
        }
    }

    client->Stop();
    if (mmcss_handle != nullptr) {
        AvRevertMmThreadCharacteristics(mmcss_handle);
    }
    if (flush_requested_.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> lock(flush_mutex_);
        flush_requested_.store(false, std::memory_order_release);
        flush_cv_.notify_all();
    }

    CloseHandle(audio_event);
    render->Release();
    client->Release();
    device->Release();
    enumerator->Release();
}

bool WasapiExclusiveEngine::start() {
    if (!open_.load(std::memory_order_acquire)) return false;
    bool expected = false;
    if (started_.compare_exchange_strong(expected, true, std::memory_order_acq_rel)) {
        if (start_event_ != nullptr) {
            SetEvent(start_event_);
        }
    }
    return true;
}

size_t WasapiExclusiveEngine::push_pcm(const float* samples, size_t count) {
    if (!open_.load(std::memory_order_acquire) ||
        stream_lost_.load(std::memory_order_acquire) ||
        ring_ == nullptr ||
        samples == nullptr ||
        count == 0) {
        return 0;
    }

    size_t offset = 0;
    while (offset < count &&
           !closing_.load(std::memory_order_acquire) &&
           !stop_requested_.load(std::memory_order_acquire) &&
           !stream_lost_.load(std::memory_order_acquire)) {
        const size_t pushed = ring_->push(samples + offset, count - offset);
        offset += pushed;

        if (!started_.load(std::memory_order_acquire) &&
            !paused_.load(std::memory_order_acquire) &&
            ring_->readable() >= prefill_samples_) {
            start();
        }

        if (offset < count) {
            Sleep(2);
        }
    }

    if (!started_.load(std::memory_order_acquire) &&
        !paused_.load(std::memory_order_acquire) &&
        ring_->readable() > 0 &&
        offset == count) {
        // If total audio is smaller than prefill_samples_, don't wait indefinitely if caller expects playback.
        // Callers with long tracks will reach prefill_samples_ within 2 blocks (~80ms).
    }

    return offset;
}

void WasapiExclusiveEngine::set_gain(float gain) noexcept {
    gain_.store(std::clamp(gain, 0.0f, 1.0f), std::memory_order_relaxed);
}

uint64_t WasapiExclusiveEngine::frames_played() const noexcept {
    return frames_played_.load(std::memory_order_relaxed);
}

void WasapiExclusiveEngine::pause() noexcept {
    paused_.store(true, std::memory_order_release);
}

void WasapiExclusiveEngine::resume() noexcept {
    paused_.store(false, std::memory_order_release);
    if (!started_.load(std::memory_order_acquire) && ring_ != nullptr && ring_->readable() > 0) {
        start();
    }
}

void WasapiExclusiveEngine::flush() {
    if (!open_.load(std::memory_order_acquire) || ring_ == nullptr) return;
    if (!started_.load(std::memory_order_acquire)) {
        ring_->reset_when_stopped();
        return;
    }
    {
        std::unique_lock<std::mutex> lock(flush_mutex_);
        flush_requested_.store(true, std::memory_order_release);
        flush_cv_.wait_for(lock, std::chrono::milliseconds(150), [this] {
            return !flush_requested_.load(std::memory_order_acquire) ||
                   closing_.load(std::memory_order_acquire);
        });
        flush_requested_.store(false, std::memory_order_release);
    }
}

void WasapiExclusiveEngine::drain() {
    if (!open_.load(std::memory_order_acquire) || ring_ == nullptr) return;
    if (!started_.load(std::memory_order_acquire) && ring_->readable() > 0) {
        paused_.store(false, std::memory_order_release);
        start();
    }
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(5);
    while (!closing_.load(std::memory_order_acquire) &&
           !stream_lost_.load(std::memory_order_acquire) &&
           ring_->readable() > 0 &&
           std::chrono::steady_clock::now() < deadline) {
        Sleep(2);
    }
    if (!closing_.load(std::memory_order_acquire) &&
        !stream_lost_.load(std::memory_order_acquire) &&
        negotiated_.buffer_ms > 0) {
        Sleep(std::min<DWORD>(negotiated_.buffer_ms, 100));
    }
}

void WasapiExclusiveEngine::close() {
    closing_.store(true, std::memory_order_release);
    stop_requested_.store(true, std::memory_order_release);
    open_.store(false, std::memory_order_release);

    if (stop_event_ != nullptr) SetEvent(stop_event_);
    if (start_event_ != nullptr) SetEvent(start_event_);

    if (worker_.joinable()) {
        worker_.join();
    }

    if (start_event_ != nullptr) {
        CloseHandle(start_event_);
        start_event_ = nullptr;
    }
    if (stop_event_ != nullptr) {
        CloseHandle(stop_event_);
        stop_event_ = nullptr;
    }
    ring_.reset();
    started_.store(false, std::memory_order_relaxed);
    paused_.store(false, std::memory_order_relaxed);
}

}  // namespace bitchord::audio
