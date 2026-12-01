# Contributing to Escale

## Build and test

Install JDK 21, the Android SDK command-line tools, SDK Platform 37.2 and Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory or let Android Studio set it in `local.properties`. From the repository root, run

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

The debug APK is in `app/build/outputs/apk/debug/`. A debug build creates its own signing key. Android 8.0 (API 26) is the oldest supported device.

## Propose a change

For a new feature, open a feature request with the problem, the steps you take today and what should happen instead. Use example service names when describing a setup. For a bug, include the Escale version, Android version and steps that reproduce it. Keep private addresses, access tokens and configuration exports out of public reports.

Keep a pull request focused on one change. Explain what a user will see and which checks you ran. For launcher, VPN, widget or accessibility changes, include the Android version and device or emulator you tried. Use the project's private reporting route for security issues. [Security policy](SECURITY.md)

## Code and design

- Follow the build versions and allowed dependencies in the [project specification](docs/spec.md).
- Keep pure Kotlin decision logic in `domain/` and cover it with JVM tests. Keep Android services, intents and Compose UI outside that layer.
- Use the active theme, short sentence-case labels and string resources under `app/src/main/res/values/`. Check touch targets, large text and TalkBack when changing a screen.
- Update the spec for a behavior change and record assumptions or device checks in the [development notes](docs/development-notes.md).
- Update the [third-party notices](THIRD_PARTY_NOTICES.md) when changing dependencies or fonts.

## License

By contributing, you agree that your contributions are licensed under the GNU General Public License v3.0 or later, the same license as Escale.
