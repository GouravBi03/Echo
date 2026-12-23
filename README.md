# ECHO

An offline, sound-driven 3D stealth game for Android. Navigate dark environments by sending sonar pulses, collecting resonance shards, and avoiding sentinels. Your sound reveals the world—but can also alert enemies.

![Echo cover artwork](app/src/main/res/drawable/echo_cover_image_1796827980733.jpg)

## Features

- Sonar pulses reveal nearby geometry and help you navigate.
- Stealth gameplay with enemy patrols, detection, and search behavior.
- Water splashes, footsteps, and procedural sound cues.
- 24 sectors across six neon-themed biomes.
- Touch joystick, sneak controls, and landscape gameplay.
- Native Kotlin UI with Jetpack Compose and an OpenGL renderer.
- Designed for offline play; no internet permission or Gemini API key is required for the current gameplay.

## Screenshots and preview artwork

The following preview images are bundled with the project.

| Sonar | Bio-Sanctum |
| --- | --- |
| ![Sonar preview](app/src/main/res/drawable/screenshot_sonar_ping_1796828513235.jpg) | ![Bio portal preview](app/src/main/res/drawable/screenshot_bio_portal_1796828515810.jpg) |
| Water splash | Solar Foundry |
| ![Water splash preview](app/src/main/res/drawable/screenshot_water_splash_1796828516393.jpg) | ![Solar gauntlet preview](app/src/main/res/drawable/screenshot_solar_gauntlet_1796828517935.jpg) |

## Play a development build

The latest verified CI build is available from [GitHub Actions](https://github.com/GouravBi03/Echo/actions/workflows/build-apk.yml). Open a successful run, download the **Echo-Android-APK** artifact, extract the ZIP, and install `app-debug.apk` on an Android device you control. GitHub may require sign-in for artifacts, and artifacts expire. This is a debug build, not a production-signed distribution.

Only install APKs from sources you trust. Android may require permission to install from the app you use to open the APK.

## Build from source

Requirements: Git, Android Studio or Android command-line SDK tools, JDK 21, Android SDK API 36 (including SDK minor API 36.1 where required), and an Android 7.0+ device or emulator (min SDK 24).

```bash
git clone https://github.com/GouravBi03/Echo.git
cd Echo
```

Open the project in Android Studio and sync Gradle. The current AI Studio signing configuration expects a local debug keystore in the repository root. If it does not exist, generate one locally (never commit it):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
chmod +x gradlew
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat` if supplied locally, or run the shell commands from Git Bash. The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. To run the app, use Android Studio's Run action or install the APK on your test device.

## Testing

```bash
./gradlew :app:testDebugUnitTest
```

The repository contains game logic tests, Robolectric UI tests, and instrumentation tests. With a device or emulator connected, run `./gradlew :app:connectedDebugAndroidTest`. The current Actions workflow builds a debug APK; a successful build alone does not prove that the tests passed.

## Project structure

- `app/src/main/java/com/example/game/` — game simulation, levels, paths and state
- `app/src/main/java/com/example/gl/` — 3D renderer, meshes and shaders
- `app/src/main/java/com/example/audio/` — procedural sound
- `app/src/main/java/com/example/ui/` — Compose UI and touch controls
- `app/src/main/res/` — Android resources and preview images
- `app/src/test/` and `app/src/androidTest/` — tests
- `.github/workflows/` — automated Android build

## Contribute

Bug reports, accessibility improvements, performance fixes, documentation, and gameplay improvements are welcome. See [Contributing](CONTRIBUTING.md). Use [GitHub Issues](https://github.com/GouravBi03/Echo/issues) for ordinary bugs and [Security](SECURITY.md) for security issues.

## License and credits

Original project code and assets for which the maintainer has redistribution rights are available under the [MIT License](LICENSE). Bundled third-party fonts retain their own licenses; see [Third-party notices](THIRD_PARTY_NOTICES.md). Dependencies retain their respective licenses.

Initially developed using Google AI Studio; maintained by GouravBi03.
