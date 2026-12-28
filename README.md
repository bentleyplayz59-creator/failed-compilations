# Compilations

An Android media compilation app. Select multiple videos and photos, arrange their order, and export one MP4 directly into **Movies/Compilations**.

## Android APK

Every push that changes the Android project triggers **Build Android APK**. You can also start it manually from the repository's Actions tab using **Build Android APK**. Download the `failed-compilations-android-apk` artifact from a successful run and install the APK on your Android phone.

The Android app uses Google's Media3 Transformer to process media locally on the phone. Source photos and videos are not uploaded. Still photos are held on screen for 3 seconds each in the exported compilation.

## Build locally

Requires JDK 17 and Gradle 8.9 or compatible. Run `gradle assembleDebug`.

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Notes

- Select at least two photos/videos.
- Photos are inserted into the timeline as 3-second stills.
- Items are exported in the displayed order.
- Keep the app open during export. Export time depends on media length, resolution, codecs, and phone performance.
