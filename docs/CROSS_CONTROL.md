# Cross Control

Cross Control links BitChord Desktop Revived and BitChord Android Connect over a reachable local network so you can control playback, switch the active playback device, and synchronize playback states across devices.

> [!IMPORTANT]
> **Compatibility Disclaimer:** BitChord Desktop Revived uses a **custom Cross Control system and protocol that is different from the original BitChord**. It is **only compatible with [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect)** and will **not** work with the original BitChord Android app.

## Requirements

- **BitChord Desktop Revived** (1.10.2 or later; **1.11.0+** is required for music video switching and active-device karaoke sync).
- A compatible **[BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect/releases)** build.
- Both devices on the same reachable local network (or reachable VPN/Tailscale interface), with BitChord running on both.
- A firewall configuration that permits the local TCP/discovery connection.

Always use compatible builds from the two repositories. Feature availability may vary by release.

## Pair your devices

1. On desktop, open **Settings → Connect** and check the connection status.
2. On Android, open **Settings → Cross Control Settings**, or **Player → Audio Output → Cross Control Settings**.
3. Select the discovered desktop and enter the pairing PIN shown on the PC. You can also use the pairing QR code or manual IP/port address where supported by your Android build.
4. If the desktop displays a connection approval request, check the device name and choose **Allow**.
5. Open **Audio Output** and select the device you want to use.

The desktop supports automatic LAN discovery, a saved 4–6 digit custom PIN, a generated PIN, and a manual endpoint. Do not share your pairing PIN or QR code publicly.

## Control and transfer playback

Open **Audio Output** to select the desktop or paired phone. Use the playback controls to play, pause, seek, change tracks, or sync supported playback modes:

- **Playback & Queue State** — Play, pause, seek, track changes, repeat, shuffle, AutoPlay, and AutoMix state synchronization.
- **Music Video & Karaoke Sync (1.11.0+)** — Synchronize music video switching and active-device 4-stem Karaoke mode over Cross Control.

Switching the active playback device is a handoff: the receiving device takes over the playback session. Wait for the switch to finish before switching again.

A connected controller can remain linked when the active speaker changes. Cross Control is not a Bluetooth audio output, a multi-room audio broadcast, or a guarantee of gapless handoff. Both devices must be able to access the selected media.

## Reconnect or remove a device

Enable automatic reconnection in desktop Connect settings if desired. Paired devices can reconnect without entering the PIN again. Use **Disconnect** to end a connection, or **Unpair** / **Forget** to remove a saved device. Pair again if needed.

## Troubleshooting

| Problem | What to try |
| --- | --- |
| Desktop not discovered | Check that both devices are on the same subnet. Avoid isolated guest Wi-Fi. Try the manual IP and port shown on desktop. |
| Original BitChord Android app won't connect | BitChord Desktop Revived uses a different Cross Control system. Install and use [BitChord Android Connect](https://github.com/Bntagaaa/BitChord-Android-Connect/releases) instead. |
| Firewall warning | Open desktop Connect settings, choose **Troubleshoot**, and review the network diagnostics. On trusted Windows networks use a Private profile when appropriate and permit BitChord through the firewall. Do not disable the entire firewall. |
| VPN or Tailscale | Try pairing manually with the reachable IP and displayed TCP port. Automatic discovery may not cross network boundaries. |
| Playback freezes or shows 0:00 | Check connectivity, reconnect the devices, and retry the handoff. Confirm the selected device can play the track locally. |
| Phone disconnects with screen off | Check Android battery restrictions; consider Unrestricted battery usage for BitChord Android Connect. |
| Pairing fails | Confirm the PIN, check for an approval prompt, and retry after any rate-limit period. |

Use **Live Status Check → Re-check** and **Copy Network Diagnostics** in desktop Connect settings when available. Review diagnostic text for private network details before posting it in a public issue.

## Privacy and limitations

Cross Control uses local-network discovery and a pairing authorization mechanism. Use it only on trusted networks; do not expose the listener to the public internet or assume that pairing provides transport encryption. Internet access may still be required for music sources. Cross-device behavior depends on compatible **BitChord Android Connect** and **BitChord Desktop Revived** builds as well as network conditions.

Report reproducible problems in the [desktop issue tracker](https://github.com/Bntagaaa/BitChord-Desktop-Revived/issues) or [Android Connect issue tracker](https://github.com/Bntagaaa/BitChord-Android-Connect/issues), including both versions, OS, and steps to reproduce.
