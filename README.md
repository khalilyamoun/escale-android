# Badboud

A native Android dashboard for self-hosted services. Your links stay on the phone, even when your server is unreachable. Health checks distinguish connectivity and server failures; VPN controls and alarms connect only when you need them.

- Local services and groups, grid/list/compact layouts, six themes and five accents.
- Share a browser URL to add it, open installed apps or Custom Tabs, and reorder services.
- Up to ten parallel HTTP health checks, per-service status, cached favicons.
- VPN schedules, hard or safe idle-off, fixed quick timers, and a Quick Settings tile.
- JSON backup/restore through Android's document picker; Flame import with selection and URL deduplication.
- A persistent log of the last 50 automation events.

Android 8.0 (API 26) or newer. No account or server component is required.

## Screenshots

Screenshots will be added after device verification: home (Graphite/Paper), setup, health checks, VPN automation, and service editor.

## VPN providers

| Provider | Control | Requirements |
| --- | --- | --- |
| Tailscale | Broadcast, then guided fallback | Installed Tailscale; app confirms actual system VPN state |
| WireGuard | Broadcast, then guided fallback | Tunnel name; enable “Allow remote control apps” in WireGuard |
| OpenVPN for Android | Guided activity | Profile name; background requests appear as notification actions |
| OpenVPN Connect | Guided | Connect/disconnect in the provider app |
| Other app / any VPN | Guided | Choose an installed app, or use Android VPN settings |
| None | Hidden | Public/local services without VPN |

Provider intents, timing, and restrictions are documented in [docs/vpn-providers.md](docs/vpn-providers.md).

## Build

Install JDK 21, Android SDK Platform 36 and Gradle **9.9.3**. This repository intentionally contains no wrapper scripts or wrapper JAR. Generate them locally:

```sh
gradle wrapper --gradle-version 9.9.3
./gradlew testDebugUnitTest lintRelease assembleDebug
```

The version catalog pins AGP **9.5.3**, Kotlin Compose/serialization **2.4.21**, and Compose BOM **2026.11.01**. AGP supplies built-in Kotlin; do not apply `org.jetbrains.kotlin.android`. Only the dependencies permitted in `SPEC.md` are used.

The maintainer supplies licensed Geist TTFs in `app/src/main/res/font/` as `geist_regular.ttf`, `geist_medium.ttf`, `geist_semibold.ttf`, and `geist_mono_regular.ttf`. The single typography definition falls back to system fonts when those files are absent; a resource keep rule preserves dynamically looked-up fonts in release builds. The implementation does not generate font binaries. See `third_party/geist/LICENSE.txt` when using the supplied fonts.

Release builds enable R8 and resource shrinking:

```sh
./gradlew assembleRelease
```

Set all four Gradle properties or environment variables to sign: `BADBOUD_KEYSTORE`, `BADBOUD_KEYSTORE_PASSWORD`, `BADBOUD_KEY_ALIAS`, `BADBOUD_KEY_PASSWORD`. Partial or missing credentials produce an unsigned release without configuring signing. Keep keystores outside the repository. APK size targets less than 4 MB; measure the release artifact after building.

## Automation

Automation uses `AlarmManager`, receivers and finite coroutines, with no permanent foreground service. Exact alarms are requested only when automation is enabled; denied access uses inexact alarms. Android and device vendors may delay alarms. Notification permission is needed for safe prompts and guided providers. Safe mode never disconnects without the user's answer.

A schedule ON protects the session from idle-off until the next schedule OFF. Quick timers deliberately end at their deadline regardless of activity. Device traffic counting is optional and uses whole-device byte counters; Android does not expose arbitrary third-party app traffic.

## Privacy and storage

No telemetry, analytics, advertisements or remote accounts. Network calls go only to configured service/check/Flame URLs and icon URLs supplied by their pages or explicit overrides. Android opens source links and services only when requested. Configuration lives in private `filesDir/config.json`, replaced atomically; runtime state is separate. Backups use the same versioned JSON document and may contain private hostnames or URL credentials. Android automatic cloud backup is disabled; use Export to choose where a backup goes.

## Verification

Pure JVM tests cover schedule and DST behavior, idle decisions, banner priority, Flame mapping, config migration/round-trip and HTTP status acceptance. See [NOTES.md](NOTES.md) for device checks and build limitations. The development sandbox cannot run Gradle or access the network; no successful Android build is claimed.

## License

[MIT](LICENSE).
