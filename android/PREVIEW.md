# Android 1.6 preview

Install over the previous Community app. In Settings, open Start screen and icon. Pick a design and save it to update the screen, launcher name and icon together. Tap the title to unlock. Wave is a breathing guide, Light lights the screen and Orbit shows the time. Weather opens a search in your browser. Choose Link to restore the original WatchLink icon. To enable phone locking, open Voice commands and choose Lock phone by voice.

The gesture opens your password prompt. If you forget it, tap Unlock. A circle can continue into the next turn without lifting your finger.

## Voice

In Commands, choose Hands-free listening, then Start listening. Approve the microphone and notifications. The first start prepares the offline English model. Try “next song”, “pause music”, “volume down” or “hey chat”. Say “stop listening” or use Stop in the notification. No audio is saved or uploaded by the voice service.

Anyone nearby can trigger a phrase. Android may require tapping a notification to launch an app. Lock WatchLink locks the app only. Stopping the service or force stopping the app ends listening. Reopen the app to restart it.

## Screen sharing

Open the 1.6 desktop app. Pair and select your phone. Approve one USB or wireless debugging connection. On the unlocked phone, choose Mirror screen or Record screen and send a request. Approve on your laptop. Recording requires a save location and confirmation. Open the app you want to share. WatchLink’s private screens can appear black. Close the video window to finish.

## Sharing

In Files, enable automatic drops for the selected phone to skip confirmation. Enable Background transfers on Android for unattended delivery.

To share text, enable Automatic in Clipboard on both devices. Keep WatchLink unlocked and in focus on Android. New text may include private information. Choose Ask first on either device to return to manual sharing.

## Local build

Set WATCHLINK_VOICE_DEPS to a folder containing vosk.aar, jna.aar and model.zip (Vosk small English US 0.15). The build verifies each SHA-256 digest. The offline packages are not in this repository. Use the signed build workflow with a private keystore for updates.

Run node tests/screens.cjs with jsdom 20 in a parent node_modules directory. These tests simulate touches. Verify microphone recognition and playback with real hardware before release.
