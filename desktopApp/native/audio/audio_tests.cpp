#include "asio_engine.hpp"
#include "audio_common.hpp"
#include "pcm_pack.hpp"
#include "spsc_ring.hpp"
#include "wasapi_exclusive.hpp"

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <limits>
#include <string>
#include <vector>

using namespace bitchord::audio;

namespace {

int g_failures = 0;

void check_impl(bool cond, const char* expr, int line) {
    if (!cond) {
        std::fprintf(stderr, "FAIL line %d: %s\n", line, expr);
        g_failures++;
    }
}

#define CHECK(expr) check_impl((expr), #expr, __LINE__)

int16_t read_i16_le(const uint8_t* p) {
    uint16_t u = static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
    return static_cast<int16_t>(u);
}

int32_t read_i32_le(const uint8_t* p) {
    uint32_t u = static_cast<uint32_t>(p[0]) |
                 (static_cast<uint32_t>(p[1]) << 8) |
                 (static_cast<uint32_t>(p[2]) << 16) |
                 (static_cast<uint32_t>(p[3]) << 24);
    return static_cast<int32_t>(u);
}

int32_t read_i32_be(const uint8_t* p) {
    uint32_t u = (static_cast<uint32_t>(p[0]) << 24) |
                 (static_cast<uint32_t>(p[1]) << 16) |
                 (static_cast<uint32_t>(p[2]) << 8) |
                 static_cast<uint32_t>(p[3]);
    return static_cast<int32_t>(u);
}

void test_pcm_pack() {
    uint8_t buf[8] = {};

    // I16 symmetric rounding, clamping, NaN/Inf guard
    write_sample(buf, 0.0f, 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 0);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 32767);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == -32768);
    write_sample(buf, 1.5f, 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 32767);
    write_sample(buf, -1.5f, 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == -32768);
    write_sample(buf, std::numeric_limits<float>::quiet_NaN(), 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 0);
    write_sample(buf, std::numeric_limits<float>::infinity(), 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 0);
    write_sample(buf, -std::numeric_limits<float>::infinity(), 1.0f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 0);

    // I24 packed 3 bytes LE
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I24);
    CHECK(buf[0] == 0xFF && buf[1] == 0xFF && buf[2] == 0x7F);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I24);
    CHECK(buf[0] == 0x00 && buf[1] == 0x00 && buf[2] == 0x80);

    // I24In32: low byte (LSB padding) MUST be 0x00, MSBs carry signed 24-bit value
    const float test_vals[] = {-1.0f, -0.5f, -0.123456f, 0.0f, 0.123456f, 0.5f, 1.0f};
    for (float v : test_vals) {
        std::memset(buf, 0xAA, sizeof(buf));
        write_sample(buf, v, 1.0f, SampleFormat::I24In32);
        CHECK(buf[0] == 0x00);
    }
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I24In32);
    CHECK(read_i32_le(buf) == 0x7FFFFF00);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I24In32);
    CHECK(static_cast<uint32_t>(read_i32_le(buf)) == 0x80000000u);

    // I32Lsb24 / 20 / 18 / 16
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Lsb24);
    CHECK(read_i32_le(buf) == 8388607);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I32Lsb24);
    CHECK(read_i32_le(buf) == -8388608);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Lsb20);
    CHECK(read_i32_le(buf) == 524287);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Lsb18);
    CHECK(read_i32_le(buf) == 131071);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Lsb16);
    CHECK(read_i32_le(buf) == 32767);

    // I32 using f64 intermediate
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32);
    CHECK(read_i32_le(buf) == 2147483647);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I32);
    CHECK(read_i32_le(buf) == (-2147483647 - 1));

    // Big-endian I32Be, I32Msb16/18/20/24 & F32 clamp
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Be);
    CHECK(read_i32_be(buf) == 2147483647);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Msb24);
    CHECK(read_i32_be(buf) == 8388607);
    write_sample(buf, -1.0f, 1.0f, SampleFormat::I32Msb24);
    CHECK(read_i32_be(buf) == -8388608);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Msb20);
    CHECK(read_i32_be(buf) == 524287);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Msb18);
    CHECK(read_i32_be(buf) == 131071);
    write_sample(buf, 1.0f, 1.0f, SampleFormat::I32Msb16);
    CHECK(read_i32_be(buf) == 32767);
    write_sample(buf, 2.0f, 1.0f, SampleFormat::F32);
    float f32_out = 0.0f;
    std::memcpy(&f32_out, buf, sizeof(float));
    CHECK(f32_out == 1.0f);

    // Gain attenuation check
    write_sample(buf, 1.0f, 0.5f, SampleFormat::I16);
    CHECK(read_i16_le(buf) == 16384);

    // Exhaustive bit-exact integer -> float32 -> PCM round-trip over all 65,536 I16 codes
    for (int32_t s16 = -32768; s16 <= 32767; ++s16) {
        const float f = static_cast<float>(s16) / 32768.0f;
        write_sample(buf, f, 1.0f, SampleFormat::I16);
        CHECK(read_i16_le(buf) == static_cast<int16_t>(s16));
        write_sample(buf, f, 1.0f, SampleFormat::I24In32);
        const int32_t expected_24_in_32 = static_cast<int32_t>(static_cast<uint32_t>(s16 * 256) << 8);
        CHECK(read_i32_le(buf) == expected_24_in_32);
    }

    // Strided signed 24-bit bit-exact round-trip through float32 (24-bit mantissa precision)
    for (int32_t s24 = -8388608; s24 <= 8388607; s24 += 131) {
        const float f = static_cast<float>(s24) / 8388608.0f;
        write_sample(buf, f, 1.0f, SampleFormat::I32Lsb24);
        CHECK(read_i32_le(buf) == s24);
    }
    write_sample(buf, static_cast<float>(8388607) / 8388608.0f, 1.0f, SampleFormat::I32Lsb24);
    CHECK(read_i32_le(buf) == 8388607);
}

void test_planar_deinterleave() {
    // 3 stereo frames: L=[0.5, -0.5, 1.0], R=[-1.0, 0.25, 0.0]
    const float interleaved[6] = {0.5f, -1.0f, -0.5f, 0.25f, 1.0f, 0.0f};
    uint8_t left_buf[12] = {};
    uint8_t right_buf[12] = {};

    write_planar_channel(interleaved, 0, 2, 3, left_buf, 1.0f, SampleFormat::I24In32);
    write_planar_channel(interleaved, 1, 2, 3, right_buf, 1.0f, SampleFormat::I24In32);

    CHECK(left_buf[0] == 0x00 && left_buf[4] == 0x00 && left_buf[8] == 0x00);
    CHECK(read_i32_le(left_buf + 0) == static_cast<int32_t>(4194304 << 8));
    CHECK(read_i32_le(left_buf + 8) == 0x7FFFFF00);
    CHECK(static_cast<uint32_t>(read_i32_le(right_buf + 0)) == 0x80000000u);
    CHECK(read_i32_le(right_buf + 8) == 0);
}

void test_rate_and_period_candidates() {
    const auto r44 = fallback_rates(44100u);
    CHECK(r44.size() == 6);
    CHECK(r44[0] == 44100u && r44[1] == 88200u);
    CHECK(r44[2] == 48000u && r44[3] == 96000u);
    CHECK(r44[4] == 192000u && r44[5] == 176400u);

    const auto r96 = fallback_rates(96000u);
    CHECK(r96[0] == 96000u && r96[1] == 192000u && r96[2] == 48000u && r96[3] == 44100u);

    const auto ch2 = candidate_channels(2u);
    CHECK(ch2.size() == 2 && ch2[0] == 2u && ch2[1] == 1u);
    const auto ch6 = candidate_channels(6u);
    CHECK(ch6.size() == 3 && ch6[0] == 6u && ch6[1] == 2u && ch6[2] == 1u);

    const auto periods = candidate_periods(100000, 30000);
    CHECK(periods.size() >= 3);
    CHECK(periods[0] == 400000 && periods[1] == 200000 && periods[2] == 100000);
}

void test_spsc_ring() {
    SampleRing ring(1024);
    CHECK(ring.capacity() == 1024);
    CHECK(ring.readable() == 0);
    CHECK(ring.writable() == 1024);

    // Push 700, pop 600, push 700 (forces wrap-around across 1024)
    std::vector<float> in1(700);
    for (size_t i = 0; i < in1.size(); ++i) in1[i] = static_cast<float>(i);
    CHECK(ring.push(in1.data(), in1.size()) == 700);
    CHECK(ring.readable() == 700);

    std::vector<float> out1(600, -99.0f);
    CHECK(ring.pop_or_zero(out1.data(), out1.size()) == 600);
    for (size_t i = 0; i < 600; ++i) CHECK(out1[i] == static_cast<float>(i));
    CHECK(ring.readable() == 100);

    std::vector<float> in2(700);
    for (size_t i = 0; i < in2.size(); ++i) in2[i] = static_cast<float>(1000 + i);
    CHECK(ring.push(in2.data(), in2.size()) == 700);
    CHECK(ring.readable() == 800);

    // Pop more than available (900 requested, 800 available -> last 100 must be 0.0f)
    std::vector<float> out2(900, -99.0f);
    CHECK(ring.pop_or_zero(out2.data(), out2.size()) == 800);
    for (size_t i = 0; i < 100; ++i) CHECK(out2[i] == static_cast<float>(600 + i));
    for (size_t i = 0; i < 700; ++i) CHECK(out2[100 + i] == static_cast<float>(1000 + i));
    for (size_t i = 800; i < 900; ++i) CHECK(out2[i] == 0.0f);

    // consumer_discard_all
    CHECK(ring.push(in1.data(), 128) == 128);
    CHECK(ring.readable() == 128);
    ring.consumer_discard_all();
    CHECK(ring.readable() == 0);

    // ring_target_frames check (~125ms on 44.1kHz, 40ms period)
    CHECK(ring_target_frames(44100u, 1764u) == 5512u);
    CHECK(next_power_of_two(2u * 5512u * 2u) == 32768u);
}

void run_wasapi_probe() {
    std::printf("\n=== WASAPI Exclusive Hardware Probe ===\n");
    const auto devs = list_wasapi_devices();
    std::printf("Active WASAPI render endpoints: %zu\n", devs.size());
    for (const auto& d : devs) {
        std::printf("  - %s | %s\n", d.name.c_str(), d.id.c_str());
    }
    if (devs.empty()) {
        std::printf("[SKIP] No active WASAPI render endpoints on this host.\n");
        return;
    }

    const WasapiProbeReport rep = probe_wasapi_exclusive_padding("", 48000u, 24u);
    std::printf(
        "Padding Probe [%s]: ok=%s rate=%u ch=%u fmt=%s buf=%u cycles=%u padEqBuf=%u errors=%u err='%s'\n",
        rep.device_name.c_str(),
        rep.ok ? "true" : "false",
        rep.sample_rate,
        rep.channels,
        rep.format_label.c_str(),
        rep.buffer_frames,
        rep.cycles_run,
        rep.padding_eq_buffer_count,
        rep.get_buffer_errors,
        rep.error.c_str());
    if (!rep.ok && rep.cycles_run == 0) {
        std::printf("[SKIP] WASAPI Exclusive unavailable on default endpoint: %s\n", rep.error.c_str());
        return;
    }
    CHECK(rep.ok);

    WasapiExclusiveEngine engine;
    NegotiatedFormat neg{};
    std::string err;
    bool lost_fired = false;
    const bool prep44_ok = engine.prepare(
        "",
        44100u,
        2u,
        16u,
        false,
        41,
        [&lost_fired](int64_t, const std::string& reason) {
            lost_fired = true;
            std::printf("WASAPI E2E 44.1k on_lost: %s\n", reason.c_str());
        },
        neg,
        err);
    std::printf("WASAPI Engine Prepare (44.1k/16): ok=%s dev='%s' rate=%u bits=%u(%s) err='%s'\n",
        prep44_ok ? "true" : "false",
        neg.device_name.c_str(),
        neg.sample_rate,
        neg.valid_bits,
        format_label(neg.sample_format),
        err.c_str());
    if (prep44_ok) {
        engine.close();
    }

    lost_fired = false;
    err.clear();
    neg = NegotiatedFormat{};
    const bool prep_ok = engine.prepare(
        "",
        48000u,
        2u,
        24u,
        false,
        42,
        [&lost_fired](int64_t, const std::string& reason) {
            lost_fired = true;
            std::printf("WASAPI E2E on_lost: %s\n", reason.c_str());
        },
        neg,
        err);
    std::printf("WASAPI Engine Prepare: ok=%s dev='%s' rate=%u bits=%u(%s) buf=%u (%ums, ring %ums) err='%s'\n",
        prep_ok ? "true" : "false",
        neg.device_name.c_str(),
        neg.sample_rate,
        neg.valid_bits,
        format_label(neg.sample_format),
        neg.buffer_frames,
        neg.buffer_ms,
        neg.ring_ms,
        err.c_str());
    CHECK(prep_ok);

    if (prep_ok) {
        const uint32_t frames = neg.sample_rate / 2u;  // 500 ms
        std::vector<float> sine(static_cast<size_t>(frames) * neg.channels, 0.0f);
        for (uint32_t f = 0; f < frames; ++f) {
            const float s = 0.001f * std::sin(2.0f * 3.1415926535f * 440.0f * f / neg.sample_rate);
            for (uint32_t c = 0; c < neg.channels; ++c) {
                sine[static_cast<size_t>(f) * neg.channels + c] = s;
            }
        }
        const size_t pushed = engine.push_pcm(sine.data(), sine.size());
        CHECK(pushed == sine.size());
        Sleep(450);
        const uint64_t played = engine.frames_played();
        std::printf("WASAPI Engine E2E: pushed=%zu samples played=%llu frames lost=%s\n",
            pushed, static_cast<unsigned long long>(played), lost_fired ? "true" : "false");
        CHECK(played > 0);
        CHECK(!lost_fired);
        engine.drain();
        engine.close();
    }
}

void run_asio_probe() {
    std::printf("\n=== Steinberg ASIO Hardware Probe ===\n");
    const auto drivers = list_asio_drivers();
    std::printf("Registered ASIO drivers: %zu\n", drivers.size());
    for (const auto& drv : drivers) {
        std::printf("  - %s | %s\n", drv.name.c_str(), drv.id.c_str());
        const AsioProbeResult res44 = probe_asio_driver(drv.id, 0, 44100u);
        std::printf(
            "    Probe 44.1k [%s]: prepared=%s rate=%u ch=%u fmt=%s buf=%u msg='%s'\n",
            drv.name.c_str(),
            res44.prepared ? "true" : "false",
            res44.sample_rate,
            res44.channels,
            res44.format_label.c_str(),
            res44.buffer_frames,
            res44.message.c_str());
        const AsioProbeResult res = probe_asio_driver(drv.id, 0, 48000u);
        std::printf(
            "    Probe [%s]: prepared=%s started=%s rate=%u ch=%u fmt=%s buf=%u callbacks=%u played=%llu msg='%s'\n",
            drv.name.c_str(),
            res.prepared ? "true" : "false",
            res.started ? "true" : "false",
            res.sample_rate,
            res.channels,
            res.format_label.c_str(),
            res.buffer_frames,
            res.callbacks_seen,
            static_cast<unsigned long long>(res.frames_played),
            res.message.c_str());
        if (res.prepared && res.started && res.callbacks_seen > 0) {
            CHECK(res.frames_played > 0);
        }
    }
}

}  // namespace

int main(int argc, char** argv) {
    bool probe_wasapi = false;
    bool probe_asio = false;
    for (int i = 1; i < argc; ++i) {
        if (std::strcmp(argv[i], "--probe-wasapi") == 0) probe_wasapi = true;
        else if (std::strcmp(argv[i], "--probe-asio") == 0) probe_asio = true;
        else if (std::strcmp(argv[i], "--e2e") == 0) {
            probe_wasapi = true;
            probe_asio = true;
        }
    }

    test_pcm_pack();
    test_planar_deinterleave();
    test_rate_and_period_candidates();
    test_spsc_ring();

    if (probe_wasapi) {
        run_wasapi_probe();
    }
    if (probe_asio) {
        run_asio_probe();
    }

    if (g_failures > 0) {
        std::fprintf(stderr, "\nUnit/Probe checks FAILED (%d failures).\n", g_failures);
        return 1;
    }
    std::printf("\nAll native C++ audio checks PASSED.\n");
    return 0;
}
