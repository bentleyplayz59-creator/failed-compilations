# Failed Compilations

An Android video compilation app. Select multiple videos from your device, arrange their order, and export one MP4 directly into **Movies/Failed Compilations**.

## Android APK

Every push that changes the Android project triggers **Build Android APK**. You can also start it manually from the repository's Actions tab using **Build Android APK**. Download the `failed-compilations-android-apk` artifact from a successful run and install the APK on your Android phone.

The Android app uses Google's Media3 Transformer to process video locally on the phone. Source videos are not uploaded to this repository.

## Build locally

Requires JDK 17 and Gradle 8.9 or compatible. Run `gradle assembleDebug`.

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Notes

- Select at least two video clips.
- The first Android version exports an MP4 in the displayed order.
- Keep the app open during export. Export time still depends on total video length, resolution, codecs, and phone performance.
