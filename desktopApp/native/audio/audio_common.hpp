#pragma once

#include "pcm_pack.hpp"

#include <algorithm>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace bitchord::audio {

enum class OutputMode : int {
    Shared = 0,
    WasapiExclusive = 1,
    Asio = 2,
};

struct AudioDeviceInfo {
    std::string id;
    std::string name;
};

struct NegotiatedFormat {
    OutputMode mode = OutputMode::Shared;
    std::string device_id;
    std::string device_name;
    uint32_t sample_rate = 0;
    uint32_t channels = 0;
    SampleFormat sample_format = SampleFormat::I16;
    uint32_t valid_bits = 16;
    uint32_t container_bytes = 2;
    bool is_float = false;
    uint32_t buffer_frames = 0;
    uint32_t buffer_ms = 0;
    uint32_t ring_ms = 0;
};

using LostCallback = std::function<void(int64_t generation, const std::string& reason)>;

inline void append_unique_u32(std::vector<uint32_t>& out, uint32_t value) {
    if (value == 0) return;
    if (std::find(out.begin(), out.end(), value) == out.end()) {
        out.push_back(value);
    }
}

inline std::vector<uint32_t> fallback_rates(uint32_t want) {
    std::vector<uint32_t> rates;
    if (want >= 8000) {
        append_unique_u32(rates, want);
        append_unique_u32(rates, want * 2u);
        if (want % 2u == 0u && want / 2u >= 44100u) {
            append_unique_u32(rates, want / 2u);
        }
    }
    static constexpr uint32_t kStandardRates[] = {
        48000u, 44100u, 96000u, 88200u, 192000u, 176400u,
    };
    for (uint32_t r : kStandardRates) {
        append_unique_u32(rates, r);
    }
    return rates;
}

inline std::vector<uint32_t> candidate_channels(uint32_t want_channels) {
    if (want_channels == 2u) {
        return {2u};
    }
    std::vector<uint32_t> channels;
    append_unique_u32(channels, std::max<uint32_t>(1u, want_channels));
    append_unique_u32(channels, 2u);
    append_unique_u32(channels, 1u);
    return channels;
}

inline std::vector<int64_t> candidate_periods(int64_t default_period, int64_t min_period) {
    const int64_t base = std::max<int64_t>({default_period, min_period, 50000});
    const int64_t raw[] = {
        400000,                             // 40 ms
        200000,                             // 20 ms
        std::max<int64_t>(base, 100000),    // >= 10 ms
        base,
        std::max<int64_t>(min_period, 50000),
    };
    std::vector<int64_t> out;
    for (int64_t p : raw) {
        if (p > 0 && std::find(out.begin(), out.end(), p) == out.end()) {
            out.push_back(p);
        }
    }
    return out;
}

inline std::string wide_to_utf8(const wchar_t* wstr) {
    if (wstr == nullptr || *wstr == L'\0') return {};
    int needed = 0;
#ifdef _WIN32
    // Forward-declared below via windows.h where used, or specialized in platform cpp
#endif
    (void)needed;
    return {};
}

}  // namespace bitchord::audio
