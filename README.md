# WatchLink

Send files and copy text between Android and your laptop over Wi-Fi. If the connection drops, pick up where you left off.

[Get WatchLink for Android, Windows or Linux](https://github.com/Victorngozi111/watchlink/releases/tag/v1.2.0-preview)

## Connect

Open WatchLink on both devices and join the same trusted network. On Android choose **Connect to laptop**, scan the QR code and approve on your laptop. If you use the six digits, compare the laptop IDs first.

## Send something

Choose files or a folder. Folders travel as ZIP archives and skip names beginning with a dot. Keep each transfer under 2 GiB. Tap **Receive** on Android to collect queued files.

To move text, choose **Send clipboard** on one device and copy on the other within five minutes. WatchLink only reads your clipboard when you ask.

## Movie mode

Open **Movie mode and display settings** before mirroring. Automatic prefers USB and can use an existing wireless ADB connection. Adjust audio timing and reopen the mirror to hear the change. Screen recording stays silent.

Choose **Mini window** to keep WatchLink on top and drop files onto it. In the active window, hold Ctrl and Shift and press M for mirror, W for mini window, T for text or F for files.

## More options

**Photo backup** sends new images from the folder you select to the paired laptop over Wi-Fi. It runs while background receiving is on, even when locked. Keep your originals.

**Record phone** saves a silent video over USB. Approve debugging only on a computer you trust. Close the recording window to finish. Linux needs scrcpy installed separately.

**Commands** work by typing or speaking. Change the phrases in **Edit commands and password**. Voice input requires on-device English recognition on Android 12 or later.

## Help

Check storage and Wi-Fi before retrying. Keep the original files in place. Transfers check file contents and can skip matching copies. Your password locks the app on your phone. It does not encrypt saved files.

This is a testing release. [Report a problem](https://github.com/Victorngozi111/watchlink/issues/new?template=bug.yml) or [suggest a feature](https://github.com/Victorngozi111/watchlink/issues/new?template=feature.yml).

[Build](BUILD.md) · [Device tests](CONTRIBUTING.md) · [MIT license](LICENSE) · [Credits](THIRD_PARTY.md)
