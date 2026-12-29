<div align="center">

<img width="1920" height="1080" alt="Dekstop (2)" src="https://github.com/user-attachments/assets/24ecc1e7-9a61-4199-81e4-cee8422c1081" />



<br>
<br>
<br>

<h1><img width="577" height="41"
     alt="BitChord Desktop Revived - YouTube Music Desktop App for Windows and Linux"
     src="https://github.com/user-attachments/assets/dc498e1b-f9c7-4d0d-a173-a4669c193e9c" /></h1>


**A desktop Youtube Music Client, with aesthetics inspired by Apple Music.**

**BitChord Desktop Revived** is a modern YouTube Music desktop app for Windows and Linux, evolving the BitChord desktop experience with active development and community-driven features. It brings together a sleek Liquid Glass interface, high-fidelity audio playback, and native desktop-first controls.


<br/>

[![Latest release](https://img.shields.io/github/v/release/Bntagaaa/BitChord-Desktop-Revived?style=for-the-badge&labelColor=0d1117)](https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases)
[![License](https://img.shields.io/github/license/Bntagaaa/BitChord-Desktop-Revived?style=for-the-badge&labelColor=0d1117)](LICENSE)
[![Downloads](https://img.shields.io/github/downloads/Bntagaaa/BitChord-Desktop-Revived/total?style=for-the-badge&labelColor=0d1117)](https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases)
[![Join Our Discord Server](https://img.shields.io/badge/JOIN%20OUR-DISCORD%20SERVER-5865F2?style=for-the-badge&logo=discord&logoColor=white)](https://discord.gg/YqCYWg4aMx)



[**Downloads**](#downloads) · [**Features**](#features) · [**Build**](#building-from-source) · [**Credits**](#credits--upstream)

</div>

> [!IMPORTANT]
> BitChord Desktop Revived is an unofficial fork of the original BitChord desktop app. I maintain and release Revived independently. I don’t collaborate with the teams behind other BitChord forks and am not affiliated with them. The credits in this README acknowledge specific code or ideas used in Revived. You can find builds I publish for Revived on the GitHub Releases page.

> For Android version Download it Here [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect/releases).

<div align="center">

<h2 id="features">✨ Highlights</h2>

<table>
  <tr>
    <td width="50%" valign="top">

#### 🎵 Playback & Audio
- **YouTube Music streaming** — search, browse, and play music directly from YouTube Music.
- **Lossless & Bit-Perfect audio** — enjoy FLAC and ALAC from supported module sources, with **WASAPI Exclusive**, **ASIO**, DSP bypass, and optional 100% volume lock on Windows.
- **4-Stem Karaoke mode** — sing along with real-time stem separation, mid-track toggling, and Cross Control active-device sync.
- **Next-Generation AutoMix** — AI-assisted beat and vocal analysis for intelligent song transitions.
- **Gapless playback & Crossfade** — seamless transitions between tracks.
- **Advanced audio controls** — equalizer, dedicated Windows Audio Configuration, and customizable audio output.
- **Music Videos** — switch smoothly between audio and music video playback, including live video in the mini-player.
- **10x Faster Offline Downloads** — powered by an OkHttp bounded-range download engine with automatic re-resolution, offline artwork caching, and instant offline playlists.
- **Local music library** — play and organize music stored on your device, including embedded ID3v2 lyrics.
- **Best Part** — jump directly to the most replayed section of a song.

#### 🔗 Connectivity & Synchronization
- **Cross Control** — remotely control and transfer playback, music video switches, and active-device karaoke between desktop and Android using [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect).
- **Secure device pairing** — encrypted communication, automatic discovery, PIN and QR pairing.
- **Google Drive Backup & Restore** — synchronize listening history, statistics, and Replay data across desktop and Android clients using BitChord Android Connect.
- **Local Backup & Restore** — export and import your data through portable JSON files.
- **Google account integration** — access personalized YouTube Music content.
- **Spotify integration** — access your Spotify library and import playlists.
- **Discord Rich Presence** — share your current listening activity with live preview.
- **ListenBrainz & Custom Scrobbling** — track your listening activity with ListenBrainz and custom ListenBrainz-compatible servers.
- **Extensible module sources** — customize supported music sources and integrations.

    </td>
    <td width="50%" valign="top">

#### 🎨 Design & Listening Experience
- **Liquid Glass & Apple Music-inspired UI** — refined desktop design featuring Liquid Glass backdrop shaders, Minimal Glass modals, floating top bars, and a redesigned sidebar with ambient edge glow.
- **System Accent & Adaptive Colors** — OS system accent color integration, Windows Mica sidebar tinting, and animated collection backdrop washes.
- **Immersive Artist Motion** — animated artist backgrounds, adaptive colors, and artist wordmarks.
- **Animated album artwork & Spotify Canvas** — bring your music to life with motion visuals (with optional Canvas toggle).
- **Advanced synchronized lyrics** — timed YouTube Music lyrics, animated word-level cascade, held-note bloom, gap dot pulse, translation, and romanization.
- **Classic & Centered Player layouts** — customize your fullscreen listening experience with interactive layout previews.
- **Dynamic mesh gradients** — immersive backgrounds generated from artwork colors.
- **Floating Mini-Player** — compact controls with expandable track scrubbing, live video, lyrics, and queue access.
- **Picture-in-Picture** — enjoy supported music visuals while using other applications.
- **Appearance customization** — light and dark themes, typography, blur, and visual effects.

#### 💻 Desktop & Library Experience
- **Designed for Windows & Linux** — desktop-focused layouts, native Windows caption/Mica, and native Linux immersive window controls (with optional OS system title bar).
- **Customizable Home & Learned Top Picks** — personalize Home sections and get smarter recommendations, Radio, and Supermix.
- **BitChord Replay** — explore listening history, top songs, artists, albums, genres, and statistics.
- **Song Credits & Artist Picker** — view YouTube stats, release dates, and full song credits, and pick which credited artist to open.
- **Organized music library** — dedicated All Playlists view, playlist search filtering, library-only search filter, albums, artists, and subscriptions.
- **Quick Search & Shortcuts** — instantly find music with `Ctrl+K` and view shortcuts with `Ctrl+/`.
- **Smooth Scrolling & Native Media Controls** — physics-based mouse-wheel scrolling, precision touchpad support, and OS media controls.
- **Unified Video Engine** — shared rendering architecture for animated artwork, Canvas, music videos, and Picture-in-Picture.
- **Smart Memory Management** — adaptive cache management, shared blur caching, and native resource optimizations.
- **Free & Open Source** — transparent, community-driven development under GPLv3.

    </td>
  </tr>
</table>

</div>


<div align="center">

<h2 id="features">Screenshots</h2>
<details open>
<summary><b>Click to expand / collapse application screenshots</b></summary>
<br/>

<table width="100%">
  <tr>
    <td width="50%" align="center"><b>Home & Player Bar</b><br/><br/><img src="https://github.com/user-attachments/assets/b6da8b99-b636-4c38-ae47-491876789563" alt="Home Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Artist Page</b><br/><br/><img src="https://github.com/user-attachments/assets/243006de-6176-4a81-91d9-d531761c4074" alt="Home with Synced Lyrics" width="100%" /></td>
  </tr>
  <tr>
    <td width="50%" align="center"><b>Explore & Recommendations</b><br/><br/><img src="https://github.com/user-attachments/assets/bf8b24ef-75d1-4f01-b6ca-3f2edcade64a" alt="Explore Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Albums</b><br/><br/><img src="https://github.com/user-attachments/assets/f38d5923-be3e-41be-91fd-459f4e6d13ea" alt="Playlist Screen" width="100%" /></td>
  </tr>
  <tr>
    <td width="50%" align="center"><b>Now Playing (Spotify Inspired) </b><br/><br/><img src="https://github.com/user-attachments/assets/715a875f-0d7a-47dc-aab1-43db94fd6e6c" alt="Library Screen" width="100%" /></td>
    <td width="50%" align="center"><b>Full Screen Player & Backdrop</b><br/><br/><img src="https://github.com/user-attachments/assets/920bfff8-7754-47cc-9a69-6be3d455990f" alt="Maximized Player Screen" width="100%" /></td>
  </tr>
</table>

</details>

---

<div align="center">
<h2 id="downloads">Download BitChord Desktop Revived</h2>

<a href="https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases" target="_blank" rel="noopener noreferrer"><img src="https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/1.9.1/yeyyeyyyyeyey-Artboard-1.svg" alt="Download BitChord Desktop Revived for Windows and Linux" height="55"/></a>
<a href="https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases" target="_blank" rel="noopener noreferrer"><img src="https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/main/yeyyeyyyyeyey-Artboard-1-copy.svg" alt="Download BitChord Desktop Revived for Windows and Linux" height="55"/></a>

**Note:** For the Android APK, download it from [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect/releases).


</div>

</div>
<div align="center">

<h2 id="building-from-source">⚙️ Build from source</h2>

</div>

**Requirements:** Java 21 and Git.

Windows (PowerShell):

```powershell
.\gradlew.bat :desktopApp:run
```

Linux:

```bash
./gradlew :desktopApp:run
```

</div>
<div align="center">

<h2 id="credits--upstream">📜 Credits and license</h2>

</div>

**BitChord Desktop — Revived** is an independent, community-maintained continuation of the original BitChord desktop application, built upon the work of the open-source community.

### Original Project

Special thanks to **[@kushagrasinghx](https://github.com/kushagrasinghx)**, the original creator of [BitChord](https://github.com/kushagrasinghx/BitChord), and all upstream contributors for building the foundation that made this project possible.

BitChord Desktop — Revived preserves the original project's core architecture while introducing desktop-focused improvements, the Visual Astra interface, and additional features for Windows and Linux.

### Acknowledgements

We would also like to recognize the following projects and their contributors:

- **[BitChord](https://github.com/kushagrasinghx/BitChord)** — The original open-source project providing the core playback engine, music integrations, and application architecture.
- **[BitChord-PC-Continued](https://github.com/jackychan4891/BitChord-PC-Continued)** — Maintained by [@jackychan4891](https://github.com/jackychan4891) and its contributors. Portions of its Apple Music artist-motion implementation, including artwork metadata handling, HLS video selection, and playback improvements, have been adapted for Revived. See [PR #71](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/71).
- **The open-source community** — Everyone who contributes code, reports issues, tests builds, or helps improve the project.

We sincerely appreciate the work and dedication of all developers whose contributions continue to make BitChord better.

<div align="center">

<h2 id="features">Lisence</h2>
<div align="center">

<div align="left">
BitChord Desktop — Revived is distributed under the **[GNU General Public License v3.0](https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/main/LICENSE)**.

This project builds upon GPL-licensed source code from the original BitChord repository and compatible community forks. Original copyright notices and applicable license terms remain in effect.

You are free to use, study, modify, and redistribute the GPL-covered source code under the terms of the license. Distributed modifications must comply with the applicable GPL requirements.

Third-party libraries, fonts, artwork, and other assets may be subject to their own licenses and usage restrictions.

<div align="left">

<div align="center">
<h2 id="features">Star History</h2>

<a href="https://www.star-history.com/?repos=bntagaaa%2Fbitchord-desktop-revived&type=timeline&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=bntagaaa/bitchord-desktop-revived&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=bntagaaa/bitchord-desktop-revived&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=bntagaaa/bitchord-desktop-revived&type=date&legend=top-left" />
 </picture>
</a>

<div align="center">
<h2 id="features">Disclaimer & Legal Notice</h2>
<div align="left">

BitChord is an independent, community-driven third-party audio player and client. It is **not** associated with Google LLC, YouTube Music, Deezer, Telegram, or any of their parent companies.

* **No Media Hosting:** BitChord does not host, upload, or store copyrighted music files. It operates strictly as an interface to scan local device storage or stream media directly from public, public-facing, or user-authenticated APIs.
* **Fair Use & API Usage:** This software is created solely for personal research, educational, and fair-use purposes. The user is entirely responsible for ensuring their usage aligns with their local copyright laws and YouTube Terms of Service.
* **No Ad-Blocking Guarantee:** While BitChord focuses on providing a clean listening environment, it does not guarantee permanent bypasses or modifications to commercial third-party platform conditions.
* **Copyleft:** BitChord is free software under the GPLv3. The license does not let anyone forbid others from selling or redistributing copies, but any distribution must come with the Corresponding Source under the same license
