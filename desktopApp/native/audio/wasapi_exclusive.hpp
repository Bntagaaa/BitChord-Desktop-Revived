#pragma once

#include "audio_common.hpp"
#include "spsc_ring.hpp"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <future>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

namespace bitchord::audio {

std::vector<AudioDeviceInfo> list_wasapi_devices();
std::string default_wasapi_device_id();

struct WasapiProbeReport {
    bool ok = false;
    std::string device_name;
    int64_t default_period_100ns = 0;
    int64_t min_period_100ns = 0;
    uint32_t sample_rate = 0;
    uint32_t channels = 0;
    std::string format_label;
    uint32_t buffer_frames = 0;
    uint32_t cycles_run = 0;
    uint32_t padding_eq_buffer_count = 0;
    uint32_t get_buffer_errors = 0;
    std::string error;
};

WasapiProbeReport probe_wasapi_exclusive_padding(const std::string& device_id, uint32_t want_rate, uint32_t want_bits);

class WasapiExclusiveEngine {
public:
    WasapiExclusiveEngine() = default;
    ~WasapiExclusiveEngine();

    WasapiExclusiveEngine(const WasapiExclusiveEngine&) = delete;
    WasapiExclusiveEngine& operator=(const WasapiExclusiveEngine&) = delete;

    bool prepare(
        const std::string& device_id,
        uint32_t want_rate,
        uint32_t want_channels,
        uint32_t want_bits,
        bool exact_rate_only,
        int64_t generation,
        LostCallback on_lost,
        NegotiatedFormat& out_negotiated,
        std::string& out_error);

    bool start();
    size_t push_pcm(const float* samples, size_t count);
    void set_gain(float gain) noexcept;
    uint64_t frames_played() const noexcept;
    void pause() noexcept;
    void resume() noexcept;
    void flush();
    void drain();
    void close();

    bool is_open() const noexcept {
        return open_.load(std::memory_order_acquire) &&
               !stream_lost_.load(std::memory_order_acquire);
    }
    const NegotiatedFormat& negotiated() const noexcept { return negotiated_; }

private:
    void worker_main(
        std::string device_id,
        uint32_t want_rate,
        uint32_t want_channels,
        uint32_t want_bits,
        bool exact_rate_only,
        int64_t generation,
        LostCallback on_lost,
        std::promise<bool>& ready_promise,
        std::string& out_error);

    std::thread worker_;
    HANDLE start_event_ = nullptr;
    HANDLE stop_event_ = nullptr;
    std::unique_ptr<SampleRing> ring_;
    NegotiatedFormat negotiated_{};
    size_t target_samples_ = 0;
    size_t prefill_samples_ = 0;

    std::atomic<bool> open_{false};
    std::atomic<bool> started_{false};
    std::atomic<bool> paused_{false};
    std::atomic<bool> closing_{false};
    std::atomic<bool> stop_requested_{false};
    std::atomic<bool> stream_lost_{false};
    std::atomic<float> gain_{1.0f};
    std::atomic<uint64_t> frames_played_{0};

    std::mutex flush_mutex_;
    std::condition_variable flush_cv_;
    std::atomic<bool> flush_requested_{false};
};

}  // namespace bitchord::audio
