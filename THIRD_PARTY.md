# Third party software

WatchLink uses [Electron](https://github.com/electron/electron) and ships the Electron and Chromium notices with each desktop build. npm dependency notices are in the installed resources/app/node_modules directory, including selfsigned, yazl and qrcode-generator.

The Windows download includes the official [scrcpy 4.1 bundle](https://github.com/Genymobile/scrcpy/releases/tag/v4.1) for USB display and recording. Its LICENSE.txt is in resources/scrcpy. The bundle includes [Android platform tools](https://android.googlesource.com/platform/packages/modules/adb/), [FFmpeg](https://ffmpeg.org/), [SDL](https://libsdl.org/) and [libusb](https://libusb.info/). The original distribution and [build instructions](https://github.com/Genymobile/scrcpy/tree/v4.1) are available upstream.

Android uses the [ZXing core library](https://github.com/zxing/zxing) 3.5.4 under [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0). Copyright ZXing authors. Camera frames are decoded on the phone.
