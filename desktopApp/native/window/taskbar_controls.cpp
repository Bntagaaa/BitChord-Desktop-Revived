#define _WIN32_WINNT 0x0A00
#define NOMINMAX
#define WIN32_LEAN_AND_MEAN

#include <jni.h>
#include <windows.h>
#include <commctrl.h>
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

// Non-zero Win32 THUMBBUTTON IDs mapped back to Kotlin's 0/1/2 indices.
constexpr UINT CMD_PREVIOUS = 1001;
constexpr UINT CMD_PLAY_PAUSE = 1002;
constexpr UINT CMD_NEXT = 1003;
constexpr UINT BUTTON_COUNT = 3;

constexpr int IMG_PREVIOUS = 0;
constexpr int IMG_PLAY = 1;
constexpr int IMG_PAUSE = 2;
constexpr int IMG_NEXT = 3;

constexpr UINT_PTR TIMER_RETRY_SYNC = 0x42435442;  // 'BCTB'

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
    BITMAPV5HEADER bi{};
    bi.bV5Size = sizeof(BITMAPV5HEADER);
    bi.bV5Width = size;
    bi.bV5Height = -size;  // top-down
    bi.bV5Planes = 1;
    bi.bV5BitCount = 32;
    bi.bV5Compression = BI_BITFIELDS;
    bi.bV5RedMask = 0x00FF0000;
    bi.bV5GreenMask = 0x0000FF00;
    bi.bV5BlueMask = 0x000000FF;
    bi.bV5AlphaMask = 0xFF000000;

    void* bits = nullptr;
    HDC screen_dc = GetDC(nullptr);
    HBITMAP color_bmp = CreateDIBSection(
        screen_dc,
        reinterpret_cast<const BITMAPINFO*>(&bi),
        DIB_RGB_COLORS,
        &bits,
        nullptr,
        0
    );
    if (screen_dc != nullptr) ReleaseDC(nullptr, screen_dc);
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
    bool sync_pending = false;
    bool sync_force_add = false;

    // Accessed strictly on the HWND's thread:
    bool com_initialized = false;
    bool com_needs_uninit = false;
    ITaskbarList3* taskbar_list = nullptr;
    bool buttons_added = false;
    bool taskbar_created_seen = false;
    int retry_remaining = 0;
    int icon_size = 0;
    bool light_theme = false;
    HIMAGELIST image_list = nullptr;
};

TaskbarState* get_state(HWND hwnd) {
    return reinterpret_cast<TaskbarState*>(GetPropW(hwnd, TASKBAR_PROPERTY));
}

void destroy_image_list(TaskbarState* state) {
    if (state->image_list != nullptr) {
        ImageList_Destroy(state->image_list);
        state->image_list = nullptr;
    }
    state->icon_size = 0;
}

bool ensure_image_list(HWND hwnd, TaskbarState* state) {
    const UINT dpi = GetDpiForWindow(hwnd);
    const UINT effective_dpi = dpi == 0 ? 96 : dpi;
    const int desired_size = std::clamp(GetSystemMetricsForDpi(SM_CXSMICON, effective_dpi), 16, 64);
    const bool desired_light = is_system_light_theme();
    if (state->image_list != nullptr &&
        state->icon_size == desired_size &&
        state->light_theme == desired_light) {
        return false;
    }

    destroy_image_list(state);
    HIMAGELIST himl = ImageList_Create(desired_size, desired_size, ILC_COLOR32 | ILC_MASK, 4, 0);
    if (himl == nullptr) return false;

    const IconKind kinds[4] = {
        IconKind::Previous,
        IconKind::Play,
        IconKind::Pause,
        IconKind::Next,
    };
    for (IconKind kind : kinds) {
        HICON icon = create_glyph_icon(kind, desired_size, desired_light);
        if (icon != nullptr) {
            ImageList_AddIcon(himl, icon);
            DestroyIcon(icon);
        }
    }

    state->image_list = himl;
    state->icon_size = desired_size;
    state->light_theme = desired_light;
    return true;
}

void schedule_retry(HWND hwnd, TaskbarState* state, int attempts, UINT delay_ms) {
    state->retry_remaining = std::max(state->retry_remaining, attempts);
    SetTimer(hwnd, TIMER_RETRY_SYNC, delay_ms, nullptr);
}

void cancel_retry(HWND hwnd, TaskbarState* state) {
    state->retry_remaining = 0;
    KillTimer(hwnd, TIMER_RETRY_SYNC);
}

void release_taskbar_list(TaskbarState* state) {
    if (state->taskbar_list != nullptr) {
        state->taskbar_list->Release();
        state->taskbar_list = nullptr;
    }
}

ITaskbarList3* ensure_taskbar_list(TaskbarState* state) {
    if (state->taskbar_list != nullptr) {
        return state->taskbar_list;
    }
    if (!state->com_initialized) {
        const HRESULT hr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
        state->com_needs_uninit = (hr == S_OK || hr == S_FALSE);
        state->com_initialized = SUCCEEDED(hr) || hr == RPC_E_CHANGED_MODE;
        if (!state->com_initialized) {
            return nullptr;
        }
    }

    ITaskbarList3* list = nullptr;
    const HRESULT create_hr = CoCreateInstance(
        CLSID_TaskbarList,
        nullptr,
        CLSCTX_INPROC_SERVER,
        IID_ITaskbarList3,
        reinterpret_cast<void**>(&list)
    );
    if (FAILED(create_hr) || list == nullptr) {
        return nullptr;
    }
    if (FAILED(list->HrInit())) {
        list->Release();
        return nullptr;
    }
    state->taskbar_list = list;
    return list;
}

void teardown_on_window_thread(HWND hwnd, TaskbarState* state) {
    cancel_retry(hwnd, state);
    destroy_image_list(state);
    release_taskbar_list(state);
    if (state->com_needs_uninit) {
        CoUninitialize();
        state->com_needs_uninit = false;
    }
    state->com_initialized = false;
    state->buttons_added = false;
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

    buttons[0].dwMask = THB_BITMAP | THB_TOOLTIP | THB_FLAGS;
    buttons[0].iId = CMD_PREVIOUS;
    buttons[0].iBitmap = IMG_PREVIOUS;
    wcscpy_s(buttons[0].szTip, L"Previous");
    buttons[0].dwFlags = can_prev ? THBF_ENABLED : THBF_DISABLED;

    buttons[1].dwMask = THB_BITMAP | THB_TOOLTIP | THB_FLAGS;
    buttons[1].iId = CMD_PLAY_PAUSE;
    buttons[1].iBitmap = playing ? IMG_PAUSE : IMG_PLAY;
    wcscpy_s(buttons[1].szTip, playing ? L"Pause" : L"Play");
    buttons[1].dwFlags = can_play_pause ? THBF_ENABLED : THBF_DISABLED;

    buttons[2].dwMask = THB_BITMAP | THB_TOOLTIP | THB_FLAGS;
    buttons[2].iId = CMD_NEXT;
    buttons[2].iBitmap = IMG_NEXT;
    wcscpy_s(buttons[2].szTip, L"Next");
    buttons[2].dwFlags = can_next ? THBF_ENABLED : THBF_DISABLED;
}

void sync_buttons(HWND hwnd, TaskbarState* state, bool force_add) {
    if (!IsWindowVisible(hwnd)) {
        return;
    }

    ITaskbarList3* list = ensure_taskbar_list(state);
    if (list == nullptr) return;

    const bool image_list_changed = ensure_image_list(hwnd, state);
    if (state->image_list == nullptr) {
        return;
    }

    THUMBBUTTON buttons[BUTTON_COUNT];
    build_buttons(state, buttons);

    if (force_add || !state->buttons_added) {
        list->ThumbBarSetImageList(hwnd, state->image_list);
        if (SUCCEEDED(list->ThumbBarAddButtons(hwnd, BUTTON_COUNT, buttons))) {
            state->buttons_added = true;
            list->ThumbBarUpdateButtons(hwnd, BUTTON_COUNT, buttons);
            cancel_retry(hwnd, state);
        }
    } else {
        if (image_list_changed) {
            list->ThumbBarSetImageList(hwnd, state->image_list);
        }
        if (FAILED(list->ThumbBarUpdateButtons(hwnd, BUTTON_COUNT, buttons))) {
            list->ThumbBarSetImageList(hwnd, state->image_list);
            if (SUCCEEDED(list->ThumbBarAddButtons(hwnd, BUTTON_COUNT, buttons))) {
                state->buttons_added = true;
                cancel_retry(hwnd, state);
            } else {
                release_taskbar_list(state);
            }
        }
    }
}

void post_taskbar_sync(HWND hwnd, TaskbarState* state, bool force_add) {
    bool should_post = false;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        if (force_add) {
            state->sync_force_add = true;
        }
        if (!state->sync_pending) {
            state->sync_pending = true;
            should_post = true;
        }
    }
    if (should_post) {
        if (!PostMessageW(hwnd, wm_taskbar_sync(), force_add ? 1 : 0, 0)) {
            std::lock_guard<std::mutex> lock(state->mutex);
            state->sync_pending = false;
        }
    }
}

LRESULT CALLBACK TaskbarWndProc(HWND hwnd, UINT msg, WPARAM wparam, LPARAM lparam) {
    TaskbarState* state = get_state(hwnd);
    if (state == nullptr) {
        return DefWindowProcW(hwnd, msg, wparam, lparam);
    }

    if (msg == wm_taskbar_created()) {
        release_taskbar_list(state);
        state->taskbar_created_seen = true;
        state->buttons_added = false;
        cancel_retry(hwnd, state);
        sync_buttons(hwnd, state, true);
        return 0;
    }

    if (msg == wm_taskbar_sync()) {
        bool force_add = (wparam != 0);
        {
            std::lock_guard<std::mutex> lock(state->mutex);
            force_add = force_add || state->sync_force_add;
            state->sync_pending = false;
            state->sync_force_add = false;
        }
        if (force_add) {
            state->buttons_added = false;
        }
        sync_buttons(hwnd, state, force_add);
        if (force_add && !state->buttons_added) {
            schedule_retry(hwnd, state, 3, 400);
        }
        return 0;
    }

    if (msg == wm_taskbar_teardown()) {
        teardown_on_window_thread(hwnd, state);
        return 0;
    }

    if (msg == WM_TIMER && wparam == TIMER_RETRY_SYNC) {
        if (state->buttons_added) {
            cancel_retry(hwnd, state);
            return 0;
        }
        if (state->retry_remaining > 0) {
            state->retry_remaining--;
            sync_buttons(hwnd, state, !state->taskbar_created_seen);
        }
        if (state->buttons_added || state->retry_remaining <= 0) {
            cancel_retry(hwnd, state);
        }
        return 0;
    }

    if (msg == WM_SHOWWINDOW && wparam == TRUE) {
        state->buttons_added = false;
        schedule_retry(hwnd, state, 2, 250);
    } else if (msg == WM_COMMAND && HIWORD(wparam) == THBN_CLICKED) {
        const UINT cmd = LOWORD(wparam);
        if (cmd == CMD_PREVIOUS) {
            notify_taskbar_button(0);
            return 0;
        } else if (cmd == CMD_PLAY_PAUSE) {
            notify_taskbar_button(1);
            return 0;
        } else if (cmd == CMD_NEXT) {
            notify_taskbar_button(2);
            return 0;
        }
    } else if (msg == WM_DPICHANGED) {
        sync_buttons(hwnd, state, false);
    } else if (msg == WM_SETTINGCHANGE && lparam != 0 &&
               wcscmp(reinterpret_cast<LPCWSTR>(lparam), L"ImmersiveColorSet") == 0) {
        sync_buttons(hwnd, state, false);
    } else if (msg == WM_NCDESTROY) {
        WNDPROC orig = state->original;
        teardown_on_window_thread(hwnd, state);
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

    if (TaskbarState* existing = get_state(hwnd)) {
        post_taskbar_sync(hwnd, existing, true);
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
    ChangeWindowMessageFilterEx(hwnd, WM_COMMAND, MSGFLT_ALLOW, nullptr);
    post_taskbar_sync(hwnd, state, true);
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
    post_taskbar_sync(hwnd, state, false);
}

}  // extern "C"
