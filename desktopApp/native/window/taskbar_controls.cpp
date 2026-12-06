#define _WIN32_WINNT 0x0A00
#define NOMINMAX
#define WIN32_LEAN_AND_MEAN

#include <jni.h>
#include <windows.h>
#include <shobjidl.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cwchar>
#include <mutex>
#include <new>
#include <vector>

namespace {

constexpr wchar_t TASKBAR_PROPERTY[] = L"BitChord.TaskbarControls.v1";

constexpr UINT BUTTON_PREVIOUS = 0;
constexpr UINT BUTTON_PLAY_PAUSE = 1;
constexpr UINT BUTTON_NEXT = 2;
constexpr UINT BUTTON_COUNT = 3;

JavaVM* g_taskbar_vm = nullptr;
jclass g_taskbar_cls = nullptr;
jmethodID g_taskbar_button_method = nullptr;
std::mutex g_taskbar_jni_mutex;

UINT wm_taskbar_created() {
    static const UINT msg = RegisterWindowMessageW(L"TaskbarButtonCreated");
    return msg;
}

UINT wm_taskbar_sync() {
    static const UINT msg = RegisterWindowMessageW(L"BitChord.TaskbarControls.Sync.v1");
    return msg;
}

UINT wm_taskbar_teardown() {
    static const UINT msg = RegisterWindowMessageW(L"BitChord.TaskbarControls.Teardown.v1");
    return msg;
}

void notify_taskbar_button(int button) {
    JavaVM* vm = nullptr;
    jclass cls = nullptr;
    jmethodID method = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_taskbar_jni_mutex);
        vm = g_taskbar_vm;
        cls = g_taskbar_cls;
        method = g_taskbar_button_method;
    }
    if (vm == nullptr || cls == nullptr || method == nullptr) return;

    JNIEnv* env = nullptr;
    bool attached = false;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK || env == nullptr) {
        if (vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&env), nullptr) != JNI_OK || env == nullptr) {
            return;
        }
        attached = true;
    }
    env->CallStaticVoidMethod(cls, method, static_cast<jint>(button));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (attached) {
        vm->DetachCurrentThread();
    }
}

class ComScope {
public:
    ComScope() : result(CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED)) {}
    ~ComScope() {
        if (result == S_OK || result == S_FALSE) {
            CoUninitialize();
        }
    }
    bool ready() const { return SUCCEEDED(result) || result == RPC_E_CHANGED_MODE; }
    HRESULT result;
};

bool is_system_light_theme() {
    DWORD value = 0;
    DWORD size = sizeof(value);
    const LSTATUS status = RegGetValueW(
        HKEY_CURRENT_USER,
        L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
        L"SystemUsesLightTheme",
        RRF_RT_REG_DWORD,
        nullptr,
        &value,
        &size
    );
    return status == ERROR_SUCCESS && value != 0;
}

enum class IconKind {
    Previous,
    Play,
    Pause,
    Next,
};

bool point_in_triangle(float px, float py, float ax, float ay, float bx, float by, float cx, float cy) {
    const float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
    const float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
    const float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
    const bool has_neg = (d1 < 0.0f) || (d2 < 0.0f) || (d3 < 0.0f);
    const bool has_pos = (d1 > 0.0f) || (d2 > 0.0f) || (d3 > 0.0f);
    return !(has_neg && has_pos);
}

bool point_in_rect(float px, float py, float left, float top, float right, float bottom) {
    return px >= left && px <= right && py >= top && py <= bottom;
}

bool sample_icon(IconKind kind, float u, float v) {
    switch (kind) {
        case IconKind::Play:
            return point_in_triangle(u, v, 0.28f, 0.16f, 0.28f, 0.84f, 0.84f, 0.50f);
        case IconKind::Pause:
            return point_in_rect(u, v, 0.23f, 0.18f, 0.41f, 0.82f) ||
                   point_in_rect(u, v, 0.59f, 0.18f, 0.77f, 0.82f);
        case IconKind::Next:
            return point_in_triangle(u, v, 0.16f, 0.19f, 0.16f, 0.81f, 0.64f, 0.50f) ||
                   point_in_rect(u, v, 0.70f, 0.19f, 0.84f, 0.81f);
        case IconKind::Previous:
            return point_in_rect(u, v, 0.16f, 0.19f, 0.30f, 0.81f) ||
                   point_in_triangle(u, v, 0.84f, 0.19f, 0.84f, 0.81f, 0.36f, 0.50f);
    }
    return false;
}

HICON create_glyph_icon(IconKind kind, int size, bool light_theme) {
    BITMAPINFO bi{};
    bi.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
    bi.bmiHeader.biWidth = size;
    bi.bmiHeader.biHeight = -size;  // top-down
    bi.bmiHeader.biPlanes = 1;
    bi.bmiHeader.biBitCount = 32;
    bi.bmiHeader.biCompression = BI_RGB;

    void* bits = nullptr;
    HBITMAP color_bmp = CreateDIBSection(nullptr, &bi, DIB_RGB_COLORS, &bits, nullptr, 0);
    if (color_bmp == nullptr || bits == nullptr) {
        if (color_bmp != nullptr) DeleteObject(color_bmp);
        return nullptr;
    }

    auto* pixels = static_cast<uint32_t*>(bits);
    const uint8_t rgb = light_theme ? 24 : 255;
    constexpr int kSamples = 4;
    constexpr float kInvSamples = 1.0f / (kSamples * kSamples);

    for (int y = 0; y < size; ++y) {
        for (int x = 0; x < size; ++x) {
            int hits = 0;
            for (int sy = 0; sy < kSamples; ++sy) {
                const float v = (static_cast<float>(y) + (static_cast<float>(sy) + 0.5f) / kSamples) /
                                static_cast<float>(size);
                for (int sx = 0; sx < kSamples; ++sx) {
                    const float u = (static_cast<float>(x) + (static_cast<float>(sx) + 0.5f) / kSamples) /
                                    static_cast<float>(size);
                    if (sample_icon(kind, u, v)) ++hits;
                }
            }
            const float alpha_f = static_cast<float>(hits) * kInvSamples;
            const uint8_t alpha = static_cast<uint8_t>(std::lround(alpha_f * 255.0f));
            const uint8_t premul = static_cast<uint8_t>(std::lround(alpha_f * rgb));
            pixels[y * size + x] =
                (static_cast<uint32_t>(alpha) << 24) |
                (static_cast<uint32_t>(premul) << 16) |
                (static_cast<uint32_t>(premul) << 8) |
                static_cast<uint32_t>(premul);
        }
    }

    std::vector<uint8_t> mask_bits(static_cast<size_t>(((size + 15) / 16) * 2 * size), 0);
    HBITMAP mask_bmp = CreateBitmap(size, size, 1, 1, mask_bits.data());
    if (mask_bmp == nullptr) {
        DeleteObject(color_bmp);
        return nullptr;
    }

    ICONINFO ii{};
    ii.fIcon = TRUE;
    ii.hbmColor = color_bmp;
    ii.hbmMask = mask_bmp;
    HICON icon = CreateIconIndirect(&ii);

    DeleteObject(mask_bmp);
    DeleteObject(color_bmp);
    return icon;
}

struct TaskbarState {
    WNDPROC original = nullptr;
    std::mutex mutex;
    bool playing = false;
    bool can_previous = false;
    bool can_play_pause = false;
    bool can_next = false;

    // Accessed strictly on the HWND's thread:
    ITaskbarList3* taskbar = nullptr;
    bool buttons_added = false;
    int icon_size = 0;
    bool light_theme = false;
    HICON icon_previous = nullptr;
    HICON icon_play = nullptr;
    HICON icon_pause = nullptr;
    HICON icon_next = nullptr;
};

TaskbarState* get_state(HWND hwnd) {
    return reinterpret_cast<TaskbarState*>(GetPropW(hwnd, TASKBAR_PROPERTY));
}

void destroy_icons(TaskbarState* state) {
    if (state->icon_previous != nullptr) { DestroyIcon(state->icon_previous); state->icon_previous = nullptr; }
    if (state->icon_play != nullptr) { DestroyIcon(state->icon_play); state->icon_play = nullptr; }
    if (state->icon_pause != nullptr) { DestroyIcon(state->icon_pause); state->icon_pause = nullptr; }
    if (state->icon_next != nullptr) { DestroyIcon(state->icon_next); state->icon_next = nullptr; }
    state->icon_size = 0;
}

void ensure_icons(HWND hwnd, TaskbarState* state) {
    const UINT dpi = GetDpiForWindow(hwnd);
    const UINT effective_dpi = dpi == 0 ? 96 : dpi;
    const int desired_size = std::clamp(GetSystemMetricsForDpi(SM_CXSMICON, effective_dpi), 16, 64);
    const bool desired_light = is_system_light_theme();
    if (state->icon_previous != nullptr &&
        state->icon_size == desired_size &&
        state->light_theme == desired_light) {
        return;
    }
    destroy_icons(state);
    state->icon_size = desired_size;
    state->light_theme = desired_light;
    state->icon_previous = create_glyph_icon(IconKind::Previous, desired_size, desired_light);
    state->icon_play = create_glyph_icon(IconKind::Play, desired_size, desired_light);
    state->icon_pause = create_glyph_icon(IconKind::Pause, desired_size, desired_light);
    state->icon_next = create_glyph_icon(IconKind::Next, desired_size, desired_light);
}

void release_taskbar(TaskbarState* state) {
    if (state->taskbar != nullptr) {
        state->taskbar->Release();
        state->taskbar = nullptr;
    }
    state->buttons_added = false;
}

void teardown_on_window_thread(TaskbarState* state) {
    release_taskbar(state);
    destroy_icons(state);
}

void build_buttons(TaskbarState* state, THUMBBUTTON (&buttons)[BUTTON_COUNT]) {
    bool playing = false;
    bool can_prev = false;
    bool can_play_pause = false;
    bool can_next = false;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        playing = state->playing;
        can_prev = state->can_previous;
        can_play_pause = state->can_play_pause;
        can_next = state->can_next;
    }

    ZeroMemory(buttons, sizeof(buttons));

    buttons[0].dwMask = THB_ICON | THB_TOOLTIP | THB_FLAGS;
    buttons[0].iId = BUTTON_PREVIOUS;
    buttons[0].hIcon = state->icon_previous;
    wcscpy_s(buttons[0].szTip, L"Previous");
    buttons[0].dwFlags = can_prev ? THBF_ENABLED : THBF_DISABLED;

    buttons[1].dwMask = THB_ICON | THB_TOOLTIP | THB_FLAGS;
    buttons[1].iId = BUTTON_PLAY_PAUSE;
    buttons[1].hIcon = playing ? state->icon_pause : state->icon_play;
    wcscpy_s(buttons[1].szTip, playing ? L"Pause" : L"Play");
    buttons[1].dwFlags = can_play_pause ? THBF_ENABLED : THBF_DISABLED;

    buttons[2].dwMask = THB_ICON | THB_TOOLTIP | THB_FLAGS;
    buttons[2].iId = BUTTON_NEXT;
    buttons[2].hIcon = state->icon_next;
    wcscpy_s(buttons[2].szTip, L"Next");
    buttons[2].dwFlags = can_next ? THBF_ENABLED : THBF_DISABLED;
}

void sync_buttons(HWND hwnd, TaskbarState* state, bool recreate_taskbar) {
    ComScope com;
    if (!com.ready()) return;

    if (recreate_taskbar) {
        release_taskbar(state);
    }

    if (state->taskbar == nullptr) {
        ITaskbarList3* list = nullptr;
        const HRESULT hr = CoCreateInstance(
            CLSID_TaskbarList,
            nullptr,
            CLSCTX_INPROC_SERVER,
            IID_ITaskbarList3,
            reinterpret_cast<void**>(&list)
        );
        if (FAILED(hr) || list == nullptr) return;
        if (FAILED(list->HrInit())) {
            list->Release();
            return;
        }
        state->taskbar = list;
    }

    ensure_icons(hwnd, state);

    THUMBBUTTON buttons[BUTTON_COUNT];
    build_buttons(state, buttons);

    if (!state->buttons_added) {
        if (SUCCEEDED(state->taskbar->ThumbBarAddButtons(hwnd, BUTTON_COUNT, buttons))) {
            state->buttons_added = true;
        }
    } else {
        state->taskbar->ThumbBarUpdateButtons(hwnd, BUTTON_COUNT, buttons);
    }
}

LRESULT CALLBACK TaskbarWndProc(HWND hwnd, UINT msg, WPARAM wparam, LPARAM lparam) {
    TaskbarState* state = get_state(hwnd);
    if (state == nullptr) {
        return DefWindowProcW(hwnd, msg, wparam, lparam);
    }

    if (msg == wm_taskbar_created()) {
        sync_buttons(hwnd, state, true);
        return 0;
    }

    if (msg == wm_taskbar_sync()) {
        sync_buttons(hwnd, state, false);
        return 0;
    }

    if (msg == wm_taskbar_teardown()) {
        teardown_on_window_thread(state);
        return 0;
    }

    if (msg == WM_COMMAND && HIWORD(wparam) == THBN_CLICKED) {
        notify_taskbar_button(static_cast<int>(LOWORD(wparam)));
        return 0;
    }

    if (msg == WM_DPICHANGED) {
        sync_buttons(hwnd, state, false);
    } else if (msg == WM_SETTINGCHANGE && lparam != 0 &&
               wcscmp(reinterpret_cast<LPCWSTR>(lparam), L"ImmersiveColorSet") == 0) {
        sync_buttons(hwnd, state, false);
    } else if (msg == WM_NCDESTROY) {
        WNDPROC orig = state->original;
        teardown_on_window_thread(state);
        RemovePropW(hwnd, TASKBAR_PROPERTY);
        if (orig != nullptr &&
            GetWindowLongPtrW(hwnd, GWLP_WNDPROC) == reinterpret_cast<LONG_PTR>(TaskbarWndProc)) {
            SetWindowLongPtrW(hwnd, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(orig));
        }
        delete state;
        return orig != nullptr ? CallWindowProcW(orig, hwnd, msg, wparam, lparam)
                               : DefWindowProcW(hwnd, msg, wparam, lparam);
    }

    return state->original != nullptr
        ? CallWindowProcW(state->original, hwnd, msg, wparam, lparam)
        : DefWindowProcW(hwnd, msg, wparam, lparam);
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsTaskbarControls_nativeAttach(
    JNIEnv* env, jclass cls, jlong hwndPtr
) {
    HWND hwnd = reinterpret_cast<HWND>(static_cast<intptr_t>(hwndPtr));
    if (!IsWindow(hwnd)) return JNI_FALSE;

    {
        std::lock_guard<std::mutex> lock(g_taskbar_jni_mutex);
        if (g_taskbar_vm == nullptr) {
            env->GetJavaVM(&g_taskbar_vm);
        }
        if (g_taskbar_cls == nullptr && cls != nullptr) {
            g_taskbar_cls = static_cast<jclass>(env->NewGlobalRef(cls));
        }
        if (g_taskbar_button_method == nullptr && g_taskbar_cls != nullptr) {
            g_taskbar_button_method = env->GetStaticMethodID(g_taskbar_cls, "onButton", "(I)V");
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                g_taskbar_button_method = nullptr;
            }
        }
    }

    if (get_state(hwnd) != nullptr) {
        PostMessageW(hwnd, wm_taskbar_sync(), 0, 0);
        return JNI_TRUE;
    }

    auto* state = new (std::nothrow) TaskbarState();
    if (state == nullptr) return JNI_FALSE;

    if (!SetPropW(hwnd, TASKBAR_PROPERTY, reinterpret_cast<HANDLE>(state))) {
        delete state;
        return JNI_FALSE;
    }

    SetLastError(0);
    const LONG_PTR prev = SetWindowLongPtrW(hwnd, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(TaskbarWndProc));
    if (prev == 0 && GetLastError() != 0) {
        RemovePropW(hwnd, TASKBAR_PROPERTY);
        delete state;
        return JNI_FALSE;
    }
    state->original = reinterpret_cast<WNDPROC>(prev);

    ChangeWindowMessageFilterEx(hwnd, wm_taskbar_created(), MSGFLT_ALLOW, nullptr);
    PostMessageW(hwnd, wm_taskbar_sync(), 0, 0);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsTaskbarControls_nativeDetach(
    JNIEnv*, jclass, jlong hwndPtr
) {
    HWND hwnd = reinterpret_cast<HWND>(static_cast<intptr_t>(hwndPtr));
    if (!IsWindow(hwnd)) return;
    TaskbarState* state = get_state(hwnd);
    if (state == nullptr) return;

    SendMessageW(hwnd, wm_taskbar_teardown(), 0, 0);
    RemovePropW(hwnd, TASKBAR_PROPERTY);
    if (state->original != nullptr &&
        GetWindowLongPtrW(hwnd, GWLP_WNDPROC) == reinterpret_cast<LONG_PTR>(TaskbarWndProc)) {
        SetWindowLongPtrW(hwnd, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(state->original));
    }
    delete state;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_desktop_DesktopWindowsTaskbarControls_nativeUpdate(
    JNIEnv*,
    jclass,
    jlong hwndPtr,
    jboolean playing,
    jboolean canPrevious,
    jboolean canPlayPause,
    jboolean canNext
) {
    HWND hwnd = reinterpret_cast<HWND>(static_cast<intptr_t>(hwndPtr));
    if (!IsWindow(hwnd)) return;
    TaskbarState* state = get_state(hwnd);
    if (state == nullptr) return;

    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->playing = (playing == JNI_TRUE);
        state->can_previous = (canPrevious == JNI_TRUE);
        state->can_play_pause = (canPlayPause == JNI_TRUE);
        state->can_next = (canNext == JNI_TRUE);
    }
    PostMessageW(hwnd, wm_taskbar_sync(), 0, 0);
}

}  // extern "C"
