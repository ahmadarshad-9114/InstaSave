# MiracleSave

This repository retains the name `InstaSave`.

MiracleSave accepts public video links from TikTok, Facebook, Instagram and YouTube. Paste a link, or choose **Share → MiracleSave** in the source app. Check the quality and tap **Download video** to start. Only download content you own or have permission to save.

**Best available** asks for the highest available resolution. 1080p, 720p and 480p are preferences. A site may offer only one rendition. Separate video and audio streams are merged on-device without upscaling. The source determines the resolution, container and codec.

Completed videos appear in **Movies/InstaSave**. Tap a recent video to open it with an installed player. The share button grants read access to that video. Up to 20 recent items come from Android's media index. Only one download runs at a time.

## Compatibility

- Android 7 or newer. On Android 7–9 grant storage access to save to the shared movies folder. On Android 10 and newer no media-library permission is required. Notifications are optional on Android 13+.
- Downloads need internet access and space for temporary files and the finished copy. Closing the screen leaves the foreground transfer running. Forcing the app to stop interrupts it.
- The app accepts individual video posts. It does not sign in, import cookies, unlock protected videos, or download a whole feed. Sites can restrict requests by network or region and may change their formats.
- The extractor runs on-device. Links are sent directly to the source service and its media hosts. The app has no custom server or account system.

## Build

Open the project in Android Studio with SDK 37 and the bundled JDK selected. From a Windows terminal with a compatible JDK in JAVA_HOME, run the following.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The APKs under `app/build/outputs/apk/debug/` are split by processor to avoid bundling multiple native runtimes. Check the device with `adb shell getprop ro.product.cpu.abi`. The Infinix X657B uses `app-armeabi-v7a-debug.apk`. Android emulators commonly use `app-x86_64-debug.apk`. Debug builds are for testing.

## Test coverage

The original single-activity Views project used JUnit 4, AndroidX Test and Espresso. Its example tests checked addition and the package name. The downloader uses Hilt for the service, activity and test dependencies. The added JVM tests cover parsing, quality choices, safe filenames and failure messages. The instrumentation suite covers screen state, sharing, validation and the native runtime.

Run `.\gradlew.bat :app:connectedDebugAndroidTest` with an isolated emulator connected. By default tests do not request public videos. The optional live test takes a `testVideo` instrumentation argument, downloads one authorized clip, checks the indexed result and decodes a frame. It deletes only the test item it created.

## Bundled components

- [youtubedl-android](https://github.com/yausername/youtubedl-android) 0.18.1 supplies the Android wrapper, Python, QuickJS and FFmpeg. The build extracts the native files on installation.
- [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12) is pinned in `app/src/main/res/raw/ytdlp` over the library resource. Its SHA-256 is `64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf`. When refreshing the extractor, verify the release, update the runtime test and check the supported links again.
- [Manrope](https://github.com/google/fonts/tree/main/ofl/manrope) and [Inter](https://github.com/google/fonts/tree/main/ofl/inter) use the SIL Open Font License. Their notices are included in the app.
- The glass styling and colors reference [Miracle Movies](https://miraclemovies.netlify.app/).

Review the bundled projects’ licenses and source distribution requirements before distributing builds.
