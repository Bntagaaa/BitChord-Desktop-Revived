<img width="1920" height="1080" alt="Desktop" src="https://github.com/user-attachments/assets/0f9457c6-90b8-4766-b494-60785528850a" />

# WE'RE REACHING 20K DOWNLOADS AND 200 STARS! 🎊🎊🎊🎊

What an incredible journey it has been!

Thank you so much to everyone who has downloaded, starred, contributed to, tested, and supported BitChord Desktop Revived. Every piece of feedback, bug report, and contribution has helped shape this project into what it is today.

We never imagined this project would grow into such an amazing community, and we're incredibly grateful for all your support. ❤️

💬 **[Join our Discord server](YOUR_DISCORD_INVITE_LINK)** to stay connected, share feedback, get the latest updates, and be part of our growing community!

## What's New


#### ✨ New Features

- **WASAPI Exclusive & ASIO Playback** — Native Windows audio output support with dedicated device negotiation, ASIO driver selection, and automatic fallback when exclusive playback is unavailable. [#269](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/269)
- **Bit-Perfect Audio** — Added a dedicated bit-perfect mode, DSP bypass, optional 100% volume lock, and strict signal-chain verification. [#269](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/269)
- **Windows Audio Configuration** — A dedicated settings page for advanced Windows audio configuration, keeping the regular audio output selector clean and simple. [#302](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/302)
- **Interactive Player Layout Previews** — Choose between Classic and Centered layouts using animated previews of the player, lyrics, and queue directly within Appearance settings. [#237](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/237)
- **Mini-Player Scrubbing** — Seek through tracks directly from the floating mini-player using an expandable progress bar with timestamps and a blurred artwork background. [#306](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/306) [#314](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/314)
- **Queue Improvements** — Added a Playing From indicator and an interactive AutoPlay toggle to both regular and fullscreen queues. [#311](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/311)
- **Custom Scrobbling Server** — Added support for custom ListenBrainz-compatible endpoints alongside existing scrobbling services. [#270](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/270)

<details>
<summary><b>🎨 UI & UX Improvements</b></summary>

- **Refreshed Sidebar** — Reorganized navigation with dedicated Library, Playlists, and Spotify Playlists sections, playlist artwork thumbnails, and a more compact account footer. [#274](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/274)
- **Redesigned Album & Playlist Pages** — Larger artwork, stronger typography, wider Play buttons, simplified metadata, dedicated Album Info, and refined track-list layouts inspired by Apple Music. [#291](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/291) [#304](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/304)
- **Redesigned Explore** — Full-bleed category artwork, bottom-aligned labels, refined typography, and more consistent corner radii. [#289](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/289)
- **Redesigned Listen Again** — Replaced the traditional track list with playlist-style artwork cards and an expandable browse grid. [#297](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/297)
- **Artist Page Refinements** — Improved section spacing, redesigned Similar Artists recommendations with circular artwork, and added album release years to Top Songs. [#290](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/290) [#310](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/310) [#312](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/312)
- **Refined Fullscreen Player** — Introduced consistent glass controls, slimmer typography, artist and album metadata, richer artwork backgrounds, and adaptive progress bars. [#286](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/286)
- **Refreshed Floating Mini-Player** — Refined compact proportions, inline favorite and menu actions, interactive artist navigation, and dedicated artwork hover effects. [#314](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/314)
- **New Context Menu Animations** — Ported container-morph animations and spring motion curves from BitChord Electron, with smoother opening, closing, and submenu transitions. [#272](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/272) [#293](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/293)
- **Unified Track Playback Indicators** — Consistent animated playback indicators and hover-to-play controls across track lists, search results, albums, playlists, and artist pages. [#303](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/303)
- **Improved Artwork Hover Controls** — Refined Play and More button placement across artwork cards, centered playback controls for Find Your Mood, and dedicated Play buttons for Top Picks. [#294](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/294) [#307](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/307)
- **Updated Player Icons** — New PiP and Now Playing icons, alongside filled active-state icons for Lyrics, Queue, and AirPlay in the fullscreen player. [#288](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/288) [#305](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/305)
- **Redesigned Account & Integrations** — A mobile-inspired settings hierarchy with dedicated Spotify and Discord pages and a refined Rich Presence preview. [#292](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/292)
- **Consistent Typography** — Refined section headings, track-list separators, letter spacing, and visual hierarchy across desktop pages. [#275](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/275)
- **Additional Visual Polish** — Added hand cursors for interactive controls and refreshed the Performance settings icon. [#301](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/301) [#315](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/315)

</details>

<details>
<summary><b>🎬 Player & Music Video Improvements</b></summary>

- **Centered Player by Default** — The Centered layout is now the default for new or unset player preferences, while the Classic layout remains available. [#280](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/280)
- **Cinematic Video Transitions** — Smoother transitions between audio and music video playback, preserving blurred album artwork while the video loads. [#279](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/279)
- **Live Mini-Player Video** — Music videos continue playing inside the floating mini-player when leaving the fullscreen player. [#279](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/279)
- **Music Video Lyrics** — Restored synchronized lyrics during music video playback. [#279](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/279)
- **Improved Music Video Selection** — Manual video selections and videos played directly from Search are now respected when Prefer Music-Only Version is enabled. [#279](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/279)

</details>

<details>
<summary><b>⚡ Performance Improvements</b></summary>

- **Smooth Scrolling** — Introduced physics-based mouse-wheel scrolling inspired by Zen and Firefox, while preserving native precision touchpad scrolling. [#273](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/273)
- **Faster Top Picks Loading** — Added persistent caching, reduced redundant network requests, and optimized recommendation artwork loading. [#268](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/268)
- **Improved Page Caching** — Reduced unnecessary page reloads and aggressive cache eviction when switching between navigation tabs. [#268](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/268)
- **Optimized Blur Rendering** — Improved Haze and Skia rendering efficiency, reduced redundant blur calculations, and introduced shared artwork blur caching. [#276](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/276)
- **Reduced UI Stuttering** — Optimized JVM garbage collection, memory management, UI recompositions, background animations, and GPU rendering. [#285](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/285)
- **Efficient Mini-Player Video Playback** — Reduced video resolution and rendering workload in the floating mini-player while preserving higher-quality fullscreen playback. [#285](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/285)
- **Improved Artwork Loading** — Reduced thumbnail flickering, optimized image decoding, and cancelled unnecessary artwork requests during scrolling. [#273](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/273)

</details>

<details>
<summary><b>🐛 Bug Fixes</b></summary>

- Fixed Discord Rich Presence displaying Metrolist instead of BitChord. [#298](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/298)
- Fixed Discord Rich Presence not connecting until Integrations was opened. [#299](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/299)
- Fixed incorrect ListenBrainz scrobbles during crossfade transitions. [#283](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/283)
- Fixed application startup freezes caused by Java Accessibility Bridge configuration on Windows. [#267](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/267)
- Fixed fullscreen window flickering and incorrect window placement restoration. [#282](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/282)
- Fixed incorrect Windows fullscreen positioning on high-DPI displays. [#284](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/284)
- Fixed invisible mini-player volume and mute icons in Light Mode. [#309](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/309)
- Fixed Light Mode compatibility for interactive player layout previews. [#308](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/308)
- Fixed Dolby audio selection and volume bar visibility.
- Fixed Windows build compatibility for desktop blur rendering patches.

</details>

<details>
<summary><b>🔧 Other Changes</b></summary>

- Music video playback is now always enabled, removing the previous Beta toggle.
- JioSaavn is now disabled by default.
- Expanded regression test coverage for audio playback, player layouts, animations, and desktop window management.

</details>

## ❤️ Contributors

Special thanks to everyone who has contributed to BitChord Desktop Revived throughout its development:

- **Ardhany** (ardhaniresky on Discord) — Discord server creation, application testing, and promotion.
- [@sanjaykumarmishra](https://github.com/sanjaykumarmishra) — WASAPI Exclusive, ASIO, and bit-perfect audio.
- [@Disguised01](https://github.com/Disguised01) — Scrobbling improvements and custom endpoint support.
- [@Judzim](https://github.com/Judzim) — ListenBrainz crossfade fixes.
- [@Padhmawathy](https://github.com/Padhmawathy) — Windows startup freeze fix.
- [@kagefortysix](https://github.com/kagefortysix) — BitChord LAN Connect and Android remote playback. [#220](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/220)
- [@anicient321](https://github.com/anicient321) — Linux MPRIS and KDE Plasma media controls. [#173](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/173)
- [@kartik2005221](https://github.com/kartik2005221) — Offline playlist downloads, mini-player actions, and window position restoration. [#154](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/154) [#160](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/160) [#162](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/162) [#163](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/163)
- [@nxfu](https://github.com/nxfu) — Local music album artwork extraction and caching. [#103](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/103)

## ⚠️ Important Notes

- Cross Control Protocol requires compatible versions of both applications (BitChord Android Connect Version 1.10.1 and BitChord Desktop Revived Version 1.10.2 or later).
- Please read the [Cross Control Documentation](https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/1.10.2-connect/docs/CROSS_CONTROL.md) and [Google Drive Backup and Restore Documentation](https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/1.10.2-connect/docs/GOOGLE_DRIVE_BACKUP.md) before using these features.
- Memory consumption may still vary depending on your operating system, hardware, enabled visual effects, and playback activity.
- The updated Windows installer addresses known packaging-related false positives but does not guarantee that every antivirus warning will disappear.

**Full Changelog:** https://github.com/Bntagaaa/BitChord-Desktop-Revived/compare/v1.10.3...1.10.4-final

---

<p align="center"><em>BitChord Desktop Revived — Your music, beautifully reimagined.</em></p>
