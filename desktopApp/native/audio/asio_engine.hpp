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

std::vector<AudioDeviceInfo> list_asio_drivers();

/**
 * Opens the vendor ASIO control panel on a dedicated COM STA thread (using the active
 * driver instance when matching, or a temporary offline instance otherwise) and pumps
 * Win32 messages so modeless/modal vendor windows work reliably.
 */
bool open_asio_control_panel(const std::string& device_id, uintptr_t hwnd_ptr, std::string& out_error);

struct AsioProbeResult {
    std::string device_id;
    std::string device_name;
    bool prepared = false;
    bool started = false;
    uint32_t sample_rate = 0;
    uint32_t channels = 0;
    uint32_t buffer_frames = 0;
    std::string format_label;
    uint64_t frames_played = 0;
    uint32_t callbacks_seen = 0;
    std::string message;
};

AsioProbeResult probe_asio_driver(const std::string& device_id, uintptr_t hwnd_ptr, uint32_t want_rate = 48000u);

class AsioEngine {
public:
    AsioEngine();
    ~AsioEngine();

    AsioEngine(const AsioEngine&) = delete;
    AsioEngine& operator=(const AsioEngine&) = delete;

    bool prepare(
        const std::string& device_id,
        uintptr_t hwnd_ptr,
        uint32_t want_rate,
        uint32_t want_channels,
        bool exact_rate_only,
        int64_t generation,
        LostCallback on_lost,
        NegotiatedFormat& out_negotiated,
        std::string& out_error);

    bool start();
    size_t push_pcm(const float* samples, size_t count);
    void set_gain(float gain) noexcept;
    uint64_t frames_played() const noexcept;
    uint32_t callbacks_seen() const noexcept;
    void pause() noexcept;
    void resume() noexcept;
    void flush();
    void drain();
    bool open_panel_if_active(const std::string& device_id, bool& out_matched, std::string& out_error);
    void close();

    bool is_open() const noexcept {
        return open_.load(std::memory_order_acquire) &&
               !stream_lost_.load(std::memory_order_acquire);
    }
    const NegotiatedFormat& negotiated() const noexcept { return negotiated_; }

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;

    void worker_main(
        std::string device_id,
        uintptr_t hwnd_ptr,
        uint32_t want_rate,
        uint32_t want_channels,
        bool exact_rate_only,
        int64_t generation,
        LostCallback on_lost,
        std::promise<bool>& ready_promise,
        std::string& out_error);

    std::thread worker_;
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
    std::atomic<uint32_t> callbacks_seen_{0};

    std::mutex cmd_mutex_;
    std::condition_variable cmd_cv_;
    bool pending_start_ = false;
    bool pending_panel_ = false;
    bool panel_done_ = false;
    bool panel_ok_ = false;
    std::string panel_error_;
};

}  // namespace bitchord::audio
