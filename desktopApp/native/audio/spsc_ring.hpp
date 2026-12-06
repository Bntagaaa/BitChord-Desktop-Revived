#pragma once

#include <algorithm>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <vector>

namespace bitchord::audio {

inline size_t next_power_of_two(size_t value) {
    size_t p = 1024;
    while (p < value) {
        p <<= 1;
    }
    return p;
}

inline uint32_t ring_target_frames(uint32_t sample_rate, uint32_t period_frames) {
    return std::max<uint32_t>({
        sample_rate / 8u,   // ~125 ms lookahead
        period_frames * 3u,
        2048u,
    });
}

/**
 * Lock-free Single-Producer Single-Consumer ring buffer of interleaved float32 PCM.
 * The audio thread (consumer) performs zero syscalls, zero locks, and zero allocations.
 */
class SampleRing {
public:
    explicit SampleRing(size_t requested_capacity_samples)
        : buffer_(next_power_of_two(std::max<size_t>(requested_capacity_samples, 1024)), 0.0f),
          mask_(buffer_.size() - 1) {}

    size_t capacity() const noexcept { return buffer_.size(); }

    size_t readable() const noexcept {
        const size_t w = write_pos_.load(std::memory_order_acquire);
        const size_t r = read_pos_.load(std::memory_order_acquire);
        return w - r;
    }

    size_t writable() const noexcept {
        const size_t w = write_pos_.load(std::memory_order_acquire);
        const size_t r = read_pos_.load(std::memory_order_acquire);
        return buffer_.size() - (w - r);
    }

    /** Producer thread only. Writes up to [count] samples and returns samples written. */
    size_t push(const float* src, size_t count) noexcept {
        if (src == nullptr || count == 0) return 0;
        const size_t w = write_pos_.load(std::memory_order_relaxed);
        const size_t r = read_pos_.load(std::memory_order_acquire);
        const size_t avail = buffer_.size() - (w - r);
        const size_t to_write = std::min(count, avail);
        if (to_write == 0) return 0;

        const size_t idx = w & mask_;
        const size_t first = std::min(to_write, buffer_.size() - idx);
        std::memcpy(buffer_.data() + idx, src, first * sizeof(float));
        const size_t second = to_write - first;
        if (second > 0) {
            std::memcpy(buffer_.data(), src + first, second * sizeof(float));
        }

        write_pos_.store(w + to_write, std::memory_order_release);
        return to_write;
    }

    /**
     * Consumer (real-time audio) thread only.
     * Pops up to [count] samples into [dst] and zero-fills any remaining shortfall.
     * Returns the count of actual non-padded samples popped from the ring.
     */
    size_t pop_or_zero(float* dst, size_t count) noexcept {
        if (dst == nullptr || count == 0) return 0;
        const size_t r = read_pos_.load(std::memory_order_relaxed);
        const size_t w = write_pos_.load(std::memory_order_acquire);
        const size_t avail = w - r;
        const size_t to_read = std::min(count, avail);

        if (to_read > 0) {
            const size_t idx = r & mask_;
            const size_t first = std::min(to_read, buffer_.size() - idx);
            std::memcpy(dst, buffer_.data() + idx, first * sizeof(float));
            const size_t second = to_read - first;
            if (second > 0) {
                std::memcpy(dst + first, buffer_.data(), second * sizeof(float));
            }
            read_pos_.store(r + to_read, std::memory_order_release);
        }

        if (to_read < count) {
            std::fill(dst + to_read, dst + count, 0.0f);
        }
        return to_read;
    }

    /** Consumer thread only: drops all currently buffered samples. */
    void consumer_discard_all() noexcept {
        const size_t w = write_pos_.load(std::memory_order_acquire);
        read_pos_.store(w, std::memory_order_release);
    }

    /** Only call when both producer and consumer are quiescent/stopped. */
    void reset_when_stopped() noexcept {
        read_pos_.store(0, std::memory_order_relaxed);
        write_pos_.store(0, std::memory_order_relaxed);
    }

private:
    std::vector<float> buffer_;
    size_t mask_;
    alignas(64) std::atomic<size_t> write_pos_{0};
    alignas(64) std::atomic<size_t> read_pos_{0};
};

}  // namespace bitchord::audio
