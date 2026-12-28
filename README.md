# WatchLink

Move files and notes between an Android phone and a Windows laptop on the same Wi-Fi network. You can also mirror your phone with scrcpy and make your own voice commands.

This is the community edition. It runs on your devices without a WatchLink account, cloud service or analytics. It’s an early source release. Testing on physical devices is still in progress.

## Pair your devices

1. [Build and open both apps](BUILD.md). Create a password on your phone.
2. Join the same trusted Wi-Fi network or hotspot. Tap **Connect to laptop** and choose your computer.
3. Compare the laptop ID on both screens. If it matches, enter the six digits on your phone and approve the request on your laptop.

Choose **Send files** on the laptop, then tap **Receive** on your phone. To send something back, tap **Send** on your phone. You can pause transfers and check your history.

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
