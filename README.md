<div align="center">

<img width="1920" height="1080" alt="image" src="https://github.com/user-attachments/assets/4f23bb5f-a0a8-4b06-b32b-c89d820595fe" />


<br>
<br>
<br>

<h1><img width="577" height="41"
     alt="BitChord Desktop Revived - YouTube Music Desktop App for Windows and Linux"
     src="https://github.com/user-attachments/assets/dc498e1b-f9c7-4d0d-a173-a4669c193e9c" /></h1>


**A desktop music experience, refined.**

**BitChord Desktop Revived** is a community-maintained BitChord PC and YouTube Music desktop app, continuing development of the original BitChord desktop experience. It brings together a polished interface, immersive playback, and desktop-first controls for Windows and Linux.


<br/>

[![Latest release](https://img.shields.io/github/v/release/Bntagaaa/BitChord-Desktop-Revived?style=for-the-badge&labelColor=0d1117)](https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases)
[![License](https://img.shields.io/github/license/Bntagaaa/BitChord-Desktop-Revived?style=for-the-badge&labelColor=0d1117)](LICENSE)
[![Downloads](https://img.shields.io/github/downloads/Bntagaaa/BitChord-Desktop-Revived/total?style=for-the-badge&labelColor=0d1117)](https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases)



[**Downloads**](#downloads) · [**Features**](#features) · [**Build**](#building-from-source) · [**Credits**](#credits--upstream)

</div>

> [!IMPORTANT]
> BitChord Desktop Revived is an unofficial fork of the original BitChord desktop app. I maintain and release Revived independently. I don’t collaborate with the teams behind other BitChord forks and am not affiliated with them. The credits in this README acknowledge specific code or ideas used in Revived. You can find builds I publish for Revived on the GitHub Releases page.




<div align="center">

<h2 id="features">✨ Highlights</h2>


- **Apple Music-Inspired Design** - A carefully crafted desktop experience inspired by Apple Music for macOS, featuring immersive artist pages, animated artwork, ambient album backgrounds, refined typography, and customizable player layouts.
- **Cross Control** - Control playback, manage queues, and seamlessly transfer your listening session between desktop and Android using [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect), with encrypted communication, automatic device discovery, and secure pairing.
- **Cloud Backup & Cross-Device Sync** - Back up and synchronize listening history, statistics, and Replay data across desktop and Android clients through Google Drive using BitChord Android Connect, with local JSON backup and restore also available.
- **Lossless & Hi-Res Audio** - Enjoy supported lossless and high-resolution audio sources, customizable audio output, equalizer, and advanced playback settings.
- **Next-Generation AutoMix** - Experience intelligent song transitions powered by AI-assisted beat and vocal analysis, synchronized artwork transitions, and customizable crossfade.
- **Immersive Motion Artwork** - Bring music to life with Apple Music Artist Motion, animated album artwork, Spotify Canvas, music videos, and Picture-in-Picture, powered by a unified video engine.
- **Advanced Synchronized Lyrics** - Enjoy animated, time-synchronized lyrics with translation, romanization, dynamic visual effects, and an immersive fullscreen listening experience.
- **Personalized Fullscreen Player** - Choose between Classic and Centered player layouts, featuring dynamic mesh gradients, artwork-inspired backgrounds, smooth transitions, and extensive appearance customization.
- **Your Music, Your Replay** - Explore listening history, personalized listening statistics, top songs, artists, albums, and genres through a dedicated Replay experience.
- **Music Discovery & Library** - Explore YouTube Music, personalized radio stations, Supermix, new releases, import Spotify playlists, and organize your music in a unified library.
- **Offline Listening** - Download songs and entire playlists for offline playback, manage local music, and enjoy your collection without an internet connection.
- **Native Desktop Experience** - Built specifically for Windows and Linux, featuring native media controls, integrated Windows title bars, customizable audio outputs, keyboard shortcuts, and system tray integration.
- **Music Service Integrations** - Connect your listening experience with Discord Rich Presence, ListenBrainz, and extensible addon support.
- **Free & Open Source** - Community-driven development with transparent source code, ongoing improvements, and no paid BitChord subscription required.
</div>

<div align="center">

<h2 id="downloads">Download BitChord Desktop Revived for Windows and Linux</h2>

<a href="https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases" target="_blank" rel="noopener noreferrer"><img src="https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/1.9.1/yeyyeyyyyeyey-Artboard-1.svg" alt="Download BitChord Desktop Revived for Windows and Linux" height="55"/></a>
<a href="https://github.com/Bntagaaa/BitChord-Desktop-Revived/releases" target="_blank" rel="noopener noreferrer"><img src="https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/main/yeyyeyyyyeyey-Artboard-1-copy.svg" alt="Download BitChord Desktop Revived for Windows and Linux" height="55"/></a>

**Note:** If you're looking for the Android APK, please download it from the [original BitChord repository](https://github.com/kushagrasinghx/BitChord/releases). This fork is focused on the desktop experience.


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

### License

BitChord Desktop — Revived is distributed under the **[GNU General Public License v3.0](https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/main/LICENSE)**.

This project builds upon GPL-licensed source code from the original BitChord repository and compatible community forks. Original copyright notices and applicable license terms remain in effect.

You are free to use, study, modify, and redistribute the GPL-covered source code under the terms of the license. Distributed modifications must comply with the applicable GPL requirements.

Third-party libraries, fonts, artwork, and other assets may be subject to their own licenses and usage restrictions.

### Disclaimer

BitChord Desktop — Revived is an **unofficial, independent community project**. It is not maintained, sponsored, or endorsed by the original BitChord developers or other referenced community forks.

This project is not affiliated with or endorsed by **YouTube, Google, Spotify, Apple**, or their respective subsidiaries. All trademarks and service names belong to their respective owners.
