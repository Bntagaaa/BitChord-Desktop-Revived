#define _WIN32_WINNT 0x0A00
#define NOMINMAX
#define WIN32_LEAN_AND_MEAN

#include <jni.h>
#include <windows.h>
#include <shellapi.h>
#include <shlobj.h>

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>

namespace {

struct OwnedWindowIcons {
    HICON big = nullptr;
    HICON small = nullptr;
};

std::mutex g_icon_mutex;
std::unordered_map<HWND, OwnedWindowIcons> g_owned_icons;

void destroy_owned(OwnedWindowIcons icons) {
    if (icons.big != nullptr) DestroyIcon(icons.big);
    if (icons.small != nullptr) DestroyIcon(icons.small);
}

std::wstring to_wstring(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const jsize length = env->GetStringLength(value);
    if (length <= 0) return {};
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) return {};
    std::wstring result(reinterpret_cast<const wchar_t*>(chars), static_cast<size_t>(length));
    env->ReleaseStringChars(value, chars);
    return result;
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsWindowIcon_nativeSetWindowIcon(
    JNIEnv* env,
    jclass,
    jlong hwndPtr,
    jstring icoPath
) {
    HWND hwnd = reinterpret_cast<HWND>(static_cast<intptr_t>(hwndPtr));
    if (!IsWindow(hwnd)) return JNI_FALSE;

    const std::wstring path = to_wstring(env, icoPath);
    if (path.empty()) return JNI_FALSE;

    const int big_w = GetSystemMetrics(SM_CXICON);
    const int big_h = GetSystemMetrics(SM_CYICON);
    const int small_w = GetSystemMetrics(SM_CXSMICON);
    const int small_h = GetSystemMetrics(SM_CYSMICON);

    HICON big_icon = static_cast<HICON>(LoadImageW(
        nullptr,
        path.c_str(),
        IMAGE_ICON,
        big_w > 0 ? big_w : 32,
        big_h > 0 ? big_h : 32,
        LR_LOADFROMFILE
    ));
    HICON small_icon = static_cast<HICON>(LoadImageW(
        nullptr,
        path.c_str(),
        IMAGE_ICON,
        small_w > 0 ? small_w : 16,
        small_h > 0 ? small_h : 16,
        LR_LOADFROMFILE
    ));

    if (big_icon == nullptr && small_icon == nullptr) {
        return JNI_FALSE;
    }

    if (big_icon != nullptr) {
        SendMessageW(hwnd, WM_SETICON, ICON_BIG, reinterpret_cast<LPARAM>(big_icon));
    }
    if (small_icon != nullptr) {
        SendMessageW(hwnd, WM_SETICON, ICON_SMALL, reinterpret_cast<LPARAM>(small_icon));
    }

    OwnedWindowIcons previous{};
    {
        std::lock_guard<std::mutex> lock(g_icon_mutex);
        auto it = g_owned_icons.find(hwnd);
        if (it != g_owned_icons.end()) {
            previous = it->second;
        }
        g_owned_icons[hwnd] = OwnedWindowIcons{
            big_icon != nullptr ? big_icon : previous.big,
            small_icon != nullptr ? small_icon : previous.small,
        };
        if (big_icon == nullptr) previous.big = nullptr;
        if (small_icon == nullptr) previous.small = nullptr;
    }
    destroy_owned(previous);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsWindowIcon_nativeReleaseWindowIcon(
    JNIEnv*,
    jclass,
    jlong hwndPtr
) {
    HWND hwnd = reinterpret_cast<HWND>(static_cast<intptr_t>(hwndPtr));
    OwnedWindowIcons removed{};
    {
        std::lock_guard<std::mutex> lock(g_icon_mutex);
        auto it = g_owned_icons.find(hwnd);
        if (it == g_owned_icons.end()) return;
        removed = it->second;
        g_owned_icons.erase(it);
    }
    destroy_owned(removed);
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsWindowIcon_nativeNotifyShellIconChange(
    JNIEnv*,
    jclass
) {
    SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, nullptr, nullptr);
}

}  // extern "C"
