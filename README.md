# fluxbg

**Your wallpaper. Your screen. Your choice.**

fluxbg is an Android wallpaper application designed primarily for Huawei phones, allowing you to turn your own images and videos into personalized home screen and lock screen wallpapers.

Crop images to fit your screen, trim videos using an editor-style timeline, preview loops and apply wallpapers to the screen you choose.

Designed for Huawei devices running EMUI 8+ and Android-based HarmonyOS versions, fluxbg is also intended to work on other Android devices.

---

## Features

- **Static wallpapers** — Select images from your gallery and customize their framing.
- **Dynamic wallpapers** — Use videos as live wallpapers.
- **Image cropping** — Resize and position the crop window with drag and pinch gestures.
- **Video trimming** — Select your preferred start and end points using a timeline.
- **Loop preview** — Preview the trimmed video range before applying it.
- **Home & lock screen** — Choose where your wallpaper is applied.
- **Still lock screen wallpapers** — Use a selected video frame as a static lock screen image.
- **Screen-adaptive cropping** — Automatically adapts the crop layout to different screen ratios.
- **Foldable support** — Accommodates a range of screen proportions.
- **Video playback optimization** — GPU-rendered playback with screen-off pause behavior.
- **Private media storage** — Selected images and videos are stored in the application's private storage.

---

## Screenshots

Screenshots and demonstrations can be added here to showcase the library, editor, timeline and wallpaper preview.

---

## Compatibility

| Platform | Support |
|---|---|
| Android | Android 8.0+ (API 26) |
| Huawei EMUI | EMUI 8+ |
| HarmonyOS | Android-based HarmonyOS versions, including HarmonyOS 2–4.x |
| Huawei Pura | Supported |
| Huawei Mate | Supported |
| Huawei nova | Supported |
| Huawei P / Y | Supported |
| Huawei foldables | Supported, subject to system compatibility |
| Other Android devices | Intended to work, compatibility may vary |
| HarmonyOS NEXT (5+) | Not supported |

---

## Getting the APK

You can install fluxbg using a prebuilt APK or build it yourself from source.

### Prebuilt APK

1. Open the repository.
2. Navigate to the `apks/` folder.
3. Download the available APK.
4. Install it on your compatible Android device.

Prebuilt APKs may not reflect the latest source code.

### Build from source

Requirements:

- Android Studio
- JDK 17 or newer
- Android SDK Platform 34

1. Clone the repository.
2. Open the project in Android Studio.
3. Allow Gradle to sync.
4. Select **Build → Build APK(s)**.

The generated APK is located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Usage

1. Install and open fluxbg.
2. Tap **Add wallpaper**.
3. Choose **Static** to select an image or **Dynamic** to select a video.
4. Adjust the crop window to frame your wallpaper.
5. For videos, use the timeline to select the portion you want to play.
6. Preview the selected video range.
7. Select **Home screen**, **Lock screen** or **Both** under Apply to.
8. Apply your wallpaper and confirm the overwrite prompt.

### Editing an existing wallpaper

Open an item from My library to adjust its crop, video range or application settings again.

### Library

Your library contains added images and videos. Switch between Images and Videos, select an item to edit it, or hold an item to delete it.

---

## Known limitations

- Live lock screen support depends on the device's EMUI or HarmonyOS version.
- Huawei Themes may override third-party live wallpapers on certain devices.
- Separate home and lock screen video settings require system support at Android 14 level, including HarmonyOS 4.2 and later.
- Older systems may use the home screen video settings for the lock screen.
- Looping relies on MediaPlayer seeking, which may cause a brief hitch at loop boundaries.
- High-resolution and long videos may consume more storage and battery.
- HTML-based animated backgrounds are not supported.
- HarmonyOS NEXT (5.0+) is not supported because it does not run Android APKs.

---

## Project structure

```text
app/src/main/java/com/me/fluxbg/
├── MainActivity.kt
├── EditorActivity.kt
├── FluxDialog.kt
├── Images.kt
├── Ui.kt
├── Thumbs.kt
├── PreviewFrame.kt
├── CropOverlayView.kt
├── TrimBarView.kt
├── FluxWallpaperService.kt
├── VideoRenderer.kt
└── Store.kt

apks/
```

---

## License

This project is licensed under the **PolyForm Noncommercial License 1.0.0**.

- Personal and educational use is permitted subject to the license terms and attribution requirements.
- Commercial use requires a separate commercial license.

For commercial licensing inquiries, contact:

`kurtislam100@gmail.com`

---

## Acknowledgements

Built by [Kurtis Lam](https://github.com/Kurtis-Lam).

