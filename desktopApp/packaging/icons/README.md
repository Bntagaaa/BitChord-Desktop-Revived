# Desktop app icons

Settings → Appearance → App icon offers 13 variants:
**Dark**, **Light**, **Default**, **Monochrome**, **Glass Red**, **Glass Dark**,
**Glass Clear**, **Glass Clear Dark**, **Neon Default**, **Neon Silver**,
**Neon Cyan**, **Neon Violet**, and **Echo Dark**.
The choice is saved per installation, independently of the UI theme, and updates
the running window and system tray without restarting playback. **Dark** is the default.

All 13 source SVGs live in `src/main/composeResources/drawable/` (relative to `desktopApp/`):
`app_icon_dark.svg`, `app_icon_light_source.svg`, `app_icon_default.svg`,
`app_icon_monochrome.svg`, `app_icon_glass_red.svg`, `app_icon_glass_dark.svg`,
`app_icon_glass_clear.svg`, `app_icon_glass_clear_dark.svg`, `app_icon_neon_default.svg`,
`app_icon_neon_silver.svg`, `app_icon_neon_cyan.svg`, `app_icon_neon_violet.svg`, and
`app_icon_echo_dark.svg`.

Both `DesktopAppIconPicker` and `DesktopWindowIcon` / `DesktopStatusNotifierController`
consume these SVG drawables directly, so Settings previews, window icons, tray icons,
and generated `.ico` / `hicolor` PNGs always stay in sync. Legacy 256 × 256 PNG exports
(`app_icon.png` and `app_icon_light.png`) are retained for compatibility where referenced.

`AppIcon.png` matches the Dark PNG; `AppIcon.ico` contains Dark at 16, 20, 24, 32, 48,
64, 128 and 256 pixels. These are the static defaults used by Linux packages,
AppImage and Windows installers.

At runtime, `DesktopWindowIcon` renders the selected SVG at 16, 20, 24, 32, 48, 64,
128 and 256 pixels for AWT/X11 `window.iconImages`, sends Windows `WM_SETICON`
(`ICON_BIG` / `ICON_SMALL`) via `bitchord_window.dll` from a generated per-variant
`.ico`, and performs best-effort syncing of existing user-owned Windows `.lnk`
shortcuts and user-local Linux `$XDG_DATA_HOME/applications/*.desktop` entries
(with `hicolor` PNGs). Some desktop environments or pinned Windows taskbar caches
may still need a refresh or relaunch to display the updated pinned icon.

To refresh the static installer assets, export `app_icon_dark.svg` with Inkscape at
256 × 256 pixels with its transparent background, copy it to `AppIcon.png`, and
generate the multi-size `AppIcon.ico` from it. No SVG renderer is needed at build time.
