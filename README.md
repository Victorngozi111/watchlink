# WatchLink

Move files and notes between Android and Windows over Wi-Fi or a hotspot. If the connection drops halfway through a batch, you can pick up where you left off without sending completed files again.

This is the community edition. It runs on your devices without a WatchLink account, cloud service or analytics. It’s an early source release. Testing on physical devices is still in progress.

## Try the queue in a browser

[Download the desktop preview](https://github.com/Victorngozi111/watchlink/releases/download/v0.2.0-preview.1/WatchLink-preview.html) and open it in your browser. Choose **Retry interrupted files**, then **Simulate Receive**. The paused PDF stays in the queue. Switch to the tablet to see its separate queue.

This preview uses sample data. It cannot connect to your phone or move files. To regenerate it from source, run `node preview/build.js` from the project root with Node.js 22.

![Desktop preview with one interrupted file, one paused file and one queued file](preview/queue.png)

## Pair your devices

1. [Build and open both apps](BUILD.md). Create a password on your phone.
2. Join the same trusted Wi-Fi network or hotspot. Tap **Connect to laptop** and choose your computer.
3. Compare the laptop ID on both screens. If it matches, enter the six digits on your phone and approve the request on your laptop.

Choose **Send files** on the laptop, then tap **Receive** on your phone. To send something back, tap **Send** on your phone. You can pause transfers and check your history.

## Recover a batch

Select the original phone on Windows. Check free storage and reconnect both devices to the same network. For interrupted or blocked outgoing files, choose **Retry interrupted files** and tap **Receive** on Android. If a file is already queued, just tap **Receive**. Files you paused stay paused.

Keep the original files in place. If a file changed size or modification time, select it again to start a fresh transfer. The limit is 2 GiB per file. For a transfer from Android, retry from the phone. [Check a copy](CONTRIBUTING.md) before deleting an original.

## Make a command

Open **Edit commands and password**, then **Add command**. Enter a phrase like *turn it up* and choose **Volume up**. Save it and try it with **Run typed command** or **Speak a command**.

Tap a saved command to change or delete it. You can also choose an installed app to open by name. Voice input listens once when you ask. It requires on-device English speech recognition on Android 12 or later. Typed commands work without a microphone.

## Mirror your phone

Install [scrcpy](https://github.com/Genymobile/scrcpy) on your laptop and put it on PATH. Connect your own phone by USB and approve debugging on that computer. Choose **Mirror Android**. Close the mirror when you finish. File transfers work without USB debugging.

## What stays on your devices

The Android password protects the app interface. It has no preset value or online reset. It does not encrypt files you’ve already saved. Password changes require the current password.

The laptop listens on the local network while the app is open. Nearby devices can see its name and ID. Pairing records and transfer history stay on each device. Received files stay in the laptop’s app data folder or in Downloads/WatchLink on Android. Sent text travels as a file. Background receiving is optional and stays active when the app interface is locked.

Use **Disconnect** on the laptop to revoke access and **Forget this laptop** on Android to clear the saved connection. Don’t expose the local ports to the internet.

## Ideas and changes

[Suggest a feature](https://github.com/Victorngozi111/watchlink/issues/new?template=feature.yml) or [join a discussion on an existing issue](https://github.com/Victorngozi111/watchlink/issues). Issues are public. Keep passwords, pairing codes and personal files out of them.

The [Android app](android) and [desktop app](desktop) are editable under the [MIT license](LICENSE). Electron, selfsigned and scrcpy have their own licenses. scrcpy is optional and distributed separately.

[Help test WatchLink](CONTRIBUTING.md) or [report a problem](https://github.com/Victorngozi111/watchlink/issues/new?template=bug.yml).
