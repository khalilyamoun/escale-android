# Badboud

Badboud keeps a self-hosted service directory on your Android phone. Links stay available offline. The dashboard shows connectivity, check results and the current VPN state, and can connect on demand when a server is unreachable.

- Organize services into groups, switch between grid, list and compact views, and drag to reorder. Six themes use Geist, Geist Mono and a cobalt accent.
- Share a URL from a browser, add it by hand, or select entries from a Flame import. Services open in their configured Android app or a Custom Tab.
- Run up to ten HTTP health checks. Home shows linked service status, and Health shows latency and the time of the last change.
- Connect on a schedule or for 30, 60 or 120 minutes. Idle-off can ask first or disconnect automatically. The event log keeps the last 50 automation events.
- Enable **Settings → Security → App lock** to require local authentication on launch. Choose immediate locking or a background grace period of 1, 5 or 15 minutes. While enabled, app lock protects the dashboard in Recents and blocks screenshots. VPN notification actions remain available.

Android 8.0 (API 26) or newer. No account or companion server is required.

## Screenshots

Device screenshots of Home, Health and VPN automation will follow device verification. The [icon concept sheet](design/logo/concepts.png) shows the selected launcher mark and two alternatives.

## VPN providers

| Provider | Control | Setup |
| --- | --- | --- |
| Tailscale | Broadcast with a guided fallback | Install Tailscale and sign in |
| WireGuard | Broadcast with a guided fallback | Enter the tunnel name, allow remote control in WireGuard and grant tunnel control when requested |
| OpenVPN for Android | Guided activity | Select or enter a profile |
| OpenVPN Connect | Guided | Connect or disconnect in the provider app |
| Other app / any VPN | Guided | Choose an installed app or use Android VPN settings |
| None | VPN controls hidden | Use public or local services directly |

Badboud observes the system VPN transport. Android can report a VPN established by another provider. Background requests that require user interaction open the provider through a notification. [Provider intents and behavior](docs/vpn-providers.md)

## Automation

An enabled schedule can protect a session overnight. For example, an ON at 22:00 suspends idle-off until the next scheduled OFF at 14:00. Fixed timers have their own off deadline. From the Quick Settings tile, tap to connect for 30 minutes or disconnect. Long-press for the other durations and automation settings.

Safe idle-off asks before disconnecting. Grant notifications for prompts and guided actions. Exact-alarm access improves timing. With inexact alarms or Doze, Android can deliver an alarm late. Optional traffic activity uses whole-device counters.

## Build

Use JDK 21, Gradle 9.9.3 and Android SDK Platform 37.2. The app uses AGP 9.5.3 with built-in Kotlin, Kotlin Compose and serialization plugins 2.4.21, Compose BOM 2026.11.01 and AndroidX Biometric 1.1.0. It targets API 37 and supports API 26 and up.

Generate the wrapper locally if needed, then build and verify.

```sh
gradle wrapper --gradle-version 9.9.3
./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease
```

Release builds use R8 and resource shrinking. Set all four Gradle properties or environment variables to sign a release APK — `BADBOUD_KEYSTORE`, `BADBOUD_KEYSTORE_PASSWORD`, `BADBOUD_KEY_ALIAS` and `BADBOUD_KEY_PASSWORD`. With incomplete credentials the release APK is unsigned. The APK size target is under 4 MB.

The four bundled Geist fonts are in `app/src/main/res/font/`. [Geist license](third_party/geist/LICENSE.txt)

## Privacy and storage

Badboud has no telemetry, ads or remote account. The app makes HTTP requests to the service, health, Flame and icon addresses you configure, including redirects and favicon links returned by those sites. On Android 17 and later, grant local network access for LAN endpoints.

Configuration is an atomic, private `config.json`. Automation state and logs are stored separately. Export and import use Android’s document picker. Exported JSON can contain private URLs and credentials. Restoring a backup preserves the receiving phone’s app-lock settings. App lock controls access to the dashboard. Android handles biometrics and device credentials.

[Implementation notes and device checks](NOTES.md) · [MIT license](LICENSE)
