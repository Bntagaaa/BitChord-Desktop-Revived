#pragma once

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

#include <string>

namespace bitchord::audio {

inline std::string wide_to_utf8_win(const wchar_t* wstr) {
    if (wstr == nullptr || *wstr == L'\0') return {};
    const int needed = WideCharToMultiByte(CP_UTF8, 0, wstr, -1, nullptr, 0, nullptr, nullptr);
    if (needed <= 1) return {};
    std::string out(static_cast<size_t>(needed - 1), '\0');
    WideCharToMultiByte(CP_UTF8, 0, wstr, -1, out.data(), needed, nullptr, nullptr);
    return out;
}

inline std::wstring utf8_to_wide_win(const std::string& str) {
    if (str.empty()) return {};
    const int needed = MultiByteToWideChar(CP_UTF8, 0, str.data(), static_cast<int>(str.size()), nullptr, 0);
    if (needed <= 0) return {};
    std::wstring out(static_cast<size_t>(needed), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, str.data(), static_cast<int>(str.size()), out.data(), needed);
    return out;
}

inline std::string format_hresult(const char* op, HRESULT hr) {
    char buf[128] = {};
    std::snprintf(buf, sizeof(buf), "%s failed (0x%08lX)", op, static_cast<unsigned long>(hr));
    return std::string(buf);
}

}  // namespace bitchord::audio
