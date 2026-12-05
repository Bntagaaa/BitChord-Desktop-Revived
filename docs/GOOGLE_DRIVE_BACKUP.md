# Google Drive Backup & Restore

BitChord's Backup and Restore feature lets you preserve supported settings and listening data, restore a backed-up device, and sync Replay listening information across devices using Google Drive.

## Requirement
- BitChord Dekstop Revived Version 1.10.2 or newer
- Google Drive Account for backup

## Get started

1. Open **Settings → Backup and Restore → Google Drive Backup**.
2. Sign in to your Google account using the browser and review the requested permission. If the browser does not open, use **Copy sign-in link**.
3. Return to BitChord after granting consent.
4. Under **Choose this device**, create a new device entry or select an existing backup to restore.
5. Use the manual sync action to create or update your backup. Check the sync status and last action for the result.

If the app displays **Setup required**, your build may lack the required OAuth configuration. Contact the build maintainer rather than entering credentials into an unofficial website.

  
## What is backed up?

| Data | Support |
| --- | --- |
| Supported application settings | Yes |
| Listening history and Replay listening data | Yes |
| Device backup identity and metadata | Yes |
| Account credentials and authentication tokens | Excluded from portable settings backups |
| Device-local settings | Excluded where required |
| Downloaded audio, cached media and complete application databases | Not promised by this feature |

This is not a full disk or library backup. Do not rely on it as the sole copy of important data such as downloaded music or playlists that are not explicitly covered.

## Automatic backup

Under **Sync**, select **Auto backup** and choose a frequency or turn it off. Automatic sync requires a signed-in account and a configured device identity. You can also sync manually. Keep the application running and connected to the internet when syncing.

## Restore a device

1. Sign in to the same Google account used for the backup.
2. Choose an existing device during initial setup, or open the device management section from **This device**.
3. Review the device name, last updated time, backup size and available listening months.
4. Select **Restore as this device** (or **Restore as** the selected device).
5. Read the confirmation and proceed only if the selected backup is correct.

> [!WARNING]
> Restoring can replace local settings and listening history. Export a local backup first if you want to preserve the current state. Check the restored data before removing any previous backup.

You can rename your device, view stored device backups, or remove a backup from the device management page. Removing a backup is different from disconnecting Google Drive.

## Local JSON backup

The **Backup and Restore** settings also provide **Export data** and **Import data**. Export creates a file named like `bitchord-backup-YYYY-MM-DD.json`. Keep it somewhere safe. Import accepts compatible BitChord backup files, including the shared Android backup format, subject to version compatibility.

## Privacy and security

BitChord requests the Google Drive application-data scope (`https://www.googleapis.com/auth/drive.appdata`). Backups are stored in the hidden app-specific Drive folder rather than the user's ordinary files. This scope does not grant access to unrelated Drive files.

Google authentication uses a browser-based OAuth flow with PKCE and a local callback. The implementation in PR #252 uses secure credential storage when available; when it is unavailable, the app warns that authorization lasts only for the current session. Do not share OAuth tokens, sign-in links or backup contents in public issues.

To disconnect, choose **Disconnect** and confirm. This stops syncing on this PC and removes downloaded peer Replay data; existing cloud backups are not deleted. You can also review or revoke BitChord's access through your [Google Account connections](https://myaccount.google.com/connections).

## Troubleshooting

| Problem | What to try |
| --- | --- |
| Setup required | Install a build with Google OAuth configuration. |
| Sign-in does not complete | Check the browser consent flow, local callback connectivity and internet access; cancel and retry if necessary. |
| Google blocks access | Confirm that the account is eligible for the OAuth application's current publication and verification status. |
| Sign-in is lost after restart | Check the secure storage warning and availability of the OS credential store. Sign in again if needed. |
| No backups appear | Verify the Google account and refresh the device list. |
| Sync or restore fails | Review the last action message, check connectivity and retry. Keep an independent local export before restoring. |

Report problems in the [GitHub issue tracker](https://github.com/Bntagaaa/BitChord-Desktop-Revived/issues). Include the app version, OS and sanitized error message.


## Will Backup, Restore and Sync work with BitChord Mobie
- Yes local backup and Google Drive sycn will fully work with my own Bitchord Mobile Fork [BitChord Android Connect build](https://github.com/Bntagaaa/BitChord-Android-Connect).
- Partially yes, with the original BitChord or other forks. Why? Google Drive Backup uses a separate OAuth configuration and app-specific storage, which means cloud backups are not directly interchangeable between different implementations. However, local JSON backup and restore have been tested and confirmed to work with the original BitChord. Compatibility with other forks may vary.
