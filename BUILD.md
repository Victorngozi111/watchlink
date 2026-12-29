# Build WatchLink on Windows

Clone the project and open PowerShell in its folder.

## Laptop

Install Node.js 22.20 or newer and npm. Run these commands from the repository root.

```powershell
cd desktop
npm ci
npm test
npm start
```

The first setup downloads dependencies. The app uses TCP 8443 for local HTTPS transfers and UDP 21377 for discovery. Keep these ports on a trusted private network.

## Android

Install JDK 17 or 21, Android SDK Platform 36 and Build Tools 36.0.0. Set JAVA_HOME and ANDROID_HOME to your JDK and SDK folders. From the repository root, run the following in PowerShell.

```powershell
./android/build.ps1
```

Install your own local build from `android/build/WatchLink.apk` on Android 11 or later. This is a debug build. The script creates a local development key under `android/build`. Keep this folder private and use a separate signing process for releases.

## Check a change

Use a small sample file. Decline the first pairing request and confirm the phone cannot receive the file. Pair again and approve. Send the file in both directions, compare it with the original, then disconnect.

Try a typed command, rename it and confirm the old phrase stops working. Test voice input separately on a supported phone. If you report a problem, include the Android and Windows versions and the steps you tried.

## Packages

Android fetches the pinned ZXing scanner on first build. For release builds set WATCHLINK_KEYSTORE and WATCHLINK_STORE_PASS privately and use the Release switch. Keep the same key for updates.

Run npm ci in desktop before packaging. From the repository root use packaging/windows.ps1 with Inno Setup 6, or bash packaging/linux.sh on an amd64 Debian system. Use a clean build directory. Windows bundles scrcpy. Linux looks for it on PATH.
