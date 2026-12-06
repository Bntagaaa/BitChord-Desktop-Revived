#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace bitchord::audio {

enum class SampleFormat {
    I16,
    I24,
    I24In32,
    I32,
    F32,
    F64,
    I16Be,
    I24Be,
    I24In32Be,
    I32Be,
    F32Be,
    F64Be,
    I32Lsb16,
    I32Lsb18,
    I32Lsb20,
    I32Lsb24,
    I32Msb16,
    I32Msb18,
    I32Msb20,
    I32Msb24,
};

inline uint32_t format_valid_bits(SampleFormat fmt) noexcept {
    switch (fmt) {
        case SampleFormat::I16:
        case SampleFormat::I16Be:
        case SampleFormat::I32Lsb16:
        case SampleFormat::I32Msb16:
            return 16;
        case SampleFormat::I32Lsb18:
        case SampleFormat::I32Msb18:
            return 18;
        case SampleFormat::I32Lsb20:
        case SampleFormat::I32Msb20:
            return 20;
        case SampleFormat::I24:
        case SampleFormat::I24Be:
        case SampleFormat::I24In32:
        case SampleFormat::I24In32Be:
        case SampleFormat::I32Lsb24:
        case SampleFormat::I32Msb24:
            return 24;
        case SampleFormat::I32:
        case SampleFormat::I32Be:
        case SampleFormat::F32:
        case SampleFormat::F32Be:
            return 32;
        case SampleFormat::F64:
        case SampleFormat::F64Be:
            return 64;
    }
    return 16;
}

inline uint32_t format_container_bytes(SampleFormat fmt) noexcept {
    switch (fmt) {
        case SampleFormat::I16:
        case SampleFormat::I16Be:
            return 2;
        case SampleFormat::I24:
        case SampleFormat::I24Be:
            return 3;
        case SampleFormat::I24In32:
        case SampleFormat::I24In32Be:
        case SampleFormat::I32:
        case SampleFormat::I32Be:
        case SampleFormat::F32:
        case SampleFormat::F32Be:
        case SampleFormat::I32Lsb16:
        case SampleFormat::I32Lsb18:
        case SampleFormat::I32Lsb20:
        case SampleFormat::I32Lsb24:
        case SampleFormat::I32Msb16:
        case SampleFormat::I32Msb18:
        case SampleFormat::I32Msb20:
        case SampleFormat::I32Msb24:
            return 4;
        case SampleFormat::F64:
        case SampleFormat::F64Be:
            return 8;
    }
    return 2;
}

inline bool format_is_float(SampleFormat fmt) noexcept {
    return fmt == SampleFormat::F32 || fmt == SampleFormat::F32Be ||
           fmt == SampleFormat::F64 || fmt == SampleFormat::F64Be;
}

inline const char* format_label(SampleFormat fmt) noexcept {
    switch (fmt) {
        case SampleFormat::I16:
        case SampleFormat::I16Be:
        case SampleFormat::I32Lsb16:
        case SampleFormat::I32Msb16:
            return "16-bit";
        case SampleFormat::I32Lsb18:
        case SampleFormat::I32Msb18:
            return "18-bit";
        case SampleFormat::I32Lsb20:
        case SampleFormat::I32Msb20:
            return "20-bit";
        case SampleFormat::I24:
        case SampleFormat::I24Be:
        case SampleFormat::I24In32:
        case SampleFormat::I24In32Be:
        case SampleFormat::I32Lsb24:
        case SampleFormat::I32Msb24:
            return "24-bit";
        case SampleFormat::I32:
        case SampleFormat::I32Be:
            return "32-bit";
        case SampleFormat::F32:
        case SampleFormat::F32Be:
            return "32-bit float";
        case SampleFormat::F64:
        case SampleFormat::F64Be:
            return "64-bit float";
    }
    return "16-bit";
}

namespace detail {

inline double sanitize_sample(float s, float gain) noexcept {
    if (!std::isfinite(s) || !std::isfinite(gain)) return 0.0;
    const double scaled = static_cast<double>(s) * static_cast<double>(gain);
    return std::clamp(scaled, -1.0, 1.0);
}

inline int16_t pack_i16(double s) noexcept {
    const long long v = std::llround(s * 32768.0);
    return static_cast<int16_t>(std::clamp<long long>(v, -32768LL, 32767LL));
}

inline int32_t pack_i18(double s) noexcept {
    const long long v = std::llround(s * 131072.0);
    return static_cast<int32_t>(std::clamp<long long>(v, -131072LL, 131071LL));
}

inline int32_t pack_i20(double s) noexcept {
    const long long v = std::llround(s * 524288.0);
    return static_cast<int32_t>(std::clamp<long long>(v, -524288LL, 524287LL));
}

inline int32_t pack_i24(double s) noexcept {
    const long long v = std::llround(s * 8388608.0);
    return static_cast<int32_t>(std::clamp<long long>(v, -8388608LL, 8388607LL));
}

inline int32_t pack_i32(double s) noexcept {
    const long long v = std::llround(s * 2147483648.0);
    return static_cast<int32_t>(std::clamp<long long>(v, -2147483648LL, 2147483647LL));
}

inline void write_u16_le(uint8_t* dst, uint16_t v) noexcept {
    dst[0] = static_cast<uint8_t>(v & 0xFFu);
    dst[1] = static_cast<uint8_t>((v >> 8) & 0xFFu);
}

inline void write_u16_be(uint8_t* dst, uint16_t v) noexcept {
    dst[0] = static_cast<uint8_t>((v >> 8) & 0xFFu);
    dst[1] = static_cast<uint8_t>(v & 0xFFu);
}

inline void write_u24_le(uint8_t* dst, int32_t v) noexcept {
    const uint32_t u = static_cast<uint32_t>(v);
    dst[0] = static_cast<uint8_t>(u & 0xFFu);
    dst[1] = static_cast<uint8_t>((u >> 8) & 0xFFu);
    dst[2] = static_cast<uint8_t>((u >> 16) & 0xFFu);
}

inline void write_u24_be(uint8_t* dst, int32_t v) noexcept {
    const uint32_t u = static_cast<uint32_t>(v);
    dst[0] = static_cast<uint8_t>((u >> 16) & 0xFFu);
    dst[1] = static_cast<uint8_t>((u >> 8) & 0xFFu);
    dst[2] = static_cast<uint8_t>(u & 0xFFu);
}

inline void write_u32_le(uint8_t* dst, uint32_t v) noexcept {
    dst[0] = static_cast<uint8_t>(v & 0xFFu);
    dst[1] = static_cast<uint8_t>((v >> 8) & 0xFFu);
    dst[2] = static_cast<uint8_t>((v >> 16) & 0xFFu);
    dst[3] = static_cast<uint8_t>((v >> 24) & 0xFFu);
}

inline void write_u32_be(uint8_t* dst, uint32_t v) noexcept {
    dst[0] = static_cast<uint8_t>((v >> 24) & 0xFFu);
    dst[1] = static_cast<uint8_t>((v >> 16) & 0xFFu);
    dst[2] = static_cast<uint8_t>((v >> 8) & 0xFFu);
    dst[3] = static_cast<uint8_t>(v & 0xFFu);
}

inline void write_u64_le(uint8_t* dst, uint64_t v) noexcept {
    for (int i = 0; i < 8; ++i) {
        dst[i] = static_cast<uint8_t>((v >> (i * 8)) & 0xFFu);
    }
}

inline void write_u64_be(uint8_t* dst, uint64_t v) noexcept {
    for (int i = 0; i < 8; ++i) {
        dst[7 - i] = static_cast<uint8_t>((v >> (i * 8)) & 0xFFu);
    }
}

}  // namespace detail

inline void write_sample(uint8_t* dst, float raw, float gain, SampleFormat fmt) noexcept {
    const double s = detail::sanitize_sample(raw, gain);
    switch (fmt) {
        case SampleFormat::I16: {
            detail::write_u16_le(dst, static_cast<uint16_t>(detail::pack_i16(s)));
            break;
        }
        case SampleFormat::I16Be: {
            detail::write_u16_be(dst, static_cast<uint16_t>(detail::pack_i16(s)));
            break;
        }
        case SampleFormat::I24: {
            detail::write_u24_le(dst, detail::pack_i24(s));
            break;
        }
        case SampleFormat::I24Be: {
            detail::write_u24_be(dst, detail::pack_i24(s));
            break;
        }
        case SampleFormat::I24In32: {
            const uint32_t shifted = static_cast<uint32_t>(detail::pack_i24(s)) << 8;
            detail::write_u32_le(dst, shifted);
            break;
        }
        case SampleFormat::I24In32Be: {
            const uint32_t shifted = static_cast<uint32_t>(detail::pack_i24(s)) << 8;
            detail::write_u32_be(dst, shifted);
            break;
        }
        case SampleFormat::I32: {
            detail::write_u32_le(dst, static_cast<uint32_t>(detail::pack_i32(s)));
            break;
        }
        case SampleFormat::I32Be: {
            detail::write_u32_be(dst, static_cast<uint32_t>(detail::pack_i32(s)));
            break;
        }
        case SampleFormat::I32Lsb16: {
            detail::write_u32_le(dst, static_cast<uint32_t>(static_cast<int32_t>(detail::pack_i16(s))));
            break;
        }
        case SampleFormat::I32Lsb18: {
            detail::write_u32_le(dst, static_cast<uint32_t>(detail::pack_i18(s)));
            break;
        }
        case SampleFormat::I32Lsb20: {
            detail::write_u32_le(dst, static_cast<uint32_t>(detail::pack_i20(s)));
            break;
        }
        case SampleFormat::I32Lsb24: {
            detail::write_u32_le(dst, static_cast<uint32_t>(detail::pack_i24(s)));
            break;
        }
        case SampleFormat::I32Msb16: {
            detail::write_u32_be(dst, static_cast<uint32_t>(static_cast<int32_t>(detail::pack_i16(s))));
            break;
        }
        case SampleFormat::I32Msb18: {
            detail::write_u32_be(dst, static_cast<uint32_t>(detail::pack_i18(s)));
            break;
        }
        case SampleFormat::I32Msb20: {
            detail::write_u32_be(dst, static_cast<uint32_t>(detail::pack_i20(s)));
            break;
        }
        case SampleFormat::I32Msb24: {
            detail::write_u32_be(dst, static_cast<uint32_t>(detail::pack_i24(s)));
            break;
        }
        case SampleFormat::F32: {
            const float f = static_cast<float>(s);
            uint32_t bits = 0;
            std::memcpy(&bits, &f, sizeof(bits));
            detail::write_u32_le(dst, bits);
            break;
        }
        case SampleFormat::F32Be: {
            const float f = static_cast<float>(s);
            uint32_t bits = 0;
            std::memcpy(&bits, &f, sizeof(bits));
            detail::write_u32_be(dst, bits);
            break;
        }
        case SampleFormat::F64: {
            uint64_t bits = 0;
            std::memcpy(&bits, &s, sizeof(bits));
            detail::write_u64_le(dst, bits);
            break;
        }
        case SampleFormat::F64Be: {
            uint64_t bits = 0;
            std::memcpy(&bits, &s, sizeof(bits));
            detail::write_u64_be(dst, bits);
            break;
        }
    }
}

inline void write_interleaved(
    const float* src,
    uint8_t* dst,
    size_t total_samples,
    float gain,
    SampleFormat fmt) noexcept {
    const uint32_t step = format_container_bytes(fmt);
    for (size_t i = 0; i < total_samples; ++i) {
        write_sample(dst + i * step, src[i], gain, fmt);
    }
}

inline void write_planar_channel(
    const float* interleaved_src,
    uint32_t channel,
    uint32_t total_channels,
    uint32_t frames,
    uint8_t* planar_dst,
    float gain,
    SampleFormat fmt) noexcept {
    const uint32_t step = format_container_bytes(fmt);
    for (uint32_t f = 0; f < frames; ++f) {
        const float sample = interleaved_src[static_cast<size_t>(f) * total_channels + channel];
        write_sample(planar_dst + static_cast<size_t>(f) * step, sample, gain, fmt);
    }
}

}  // namespace bitchord::audio
