# Badboud

Badboud keeps a self-hosted service directory on your Android phone. The directory holds links and installed apps, including personal and work-profile copies. The dashboard shows connectivity, check results and the current VPN state, and can connect on demand when a server is unreachable.

- Tap the name at the top left of Home to switch setups. Each setup keeps its own services, VPN, schedules and history. You can keep up to ten for different machines or uses.
- Organize services into groups, switch between grid, list and compact views, and drag to reorder. Graphite is the default among ten built-in themes.
- Share a URL from a browser, add it by hand, or select entries from a Flame import. Services open in their configured Android app or a Custom Tab.
- Run up to ten health checks per setup. Services with a reachability URL or linked check show a quality indicator. Hold a service for probe history, HTTP, TLS, latency, group and usage details. A failed probe shows a red cross immediately.
- Turn the VPN on for a schedule or a fixed timer. Badboud can ask before turning it off after you leave or when a setup is idle. The event log keeps the last 50 automation events.
- Enable **Settings → Security → App lock** to require local authentication on launch. Badboud opens the system prompt automatically once the dashboard has focus. Cancelling leaves an Unlock button. Choose immediate locking or a background grace period of 1, 5 or 15 minutes. While enabled, app lock protects the dashboard in Recents and blocks screenshots. VPN notification actions remain available.

Android 8.0 (API 26) or newer. No account or companion server is required.

## Screenshots

Device screenshots of Home, Health and VPN automation will follow device verification. The [icon concept sheet](design/logo/concepts.png) shows the selected launcher mark and two alternatives.

## Appearance

Open **Settings → Appearance → Theme** to select a theme. Graphite uses cobalt on charcoal, Ink has a black background, and Terminal uses amber and Geist Mono. System switches between Graphite and Paper with Android’s light or dark setting.

Choose **Customize** to make an editable copy. The home preview reflects your colors, corner radius, density, icons, font and layout. Colors accept hex values or swatches. The editor flags text contrast below 4.5:1. Rename and Duplicate manage copies. Reset to built-in selects the original and keeps the copy for later.

## Using Badboud as Home

Open **Settings → Launcher → Use as home screen**, then select Badboud in Android’s chooser.
**Apps** opens the searchable drawer. Press Enter to launch the first match, or hold an app for
App info, uninstall, pinning or **Add to services**. The dock sits below services. The launcher settings also control
wallpaper and system bars. Home returns to the directory. With app lock active, the drawer,
dialer and emergency dialer remain accessible.

Hold and release an item for its menu, or hold and drag to reposition it. Group headers accept
services, including empty groups in edit mode. Move actions are also available through TalkBack.
Configure suggestions in a theme’s layout. **Settings → Privacy** controls external app usage
access and clears local opening history.

## Working with services

Choose **+ → App** to add Immich, Home Assistant, Jellyfin or another installed app.
Pick the personal or work copy, choose a group and save. **Needs VPN** is on by default.
To monitor its server, add a reachability URL or link a health check. Tapping the entry
always launches the app. A long press shows its package, version, profile and VPN state.
Edit a service to switch between App and Link while keeping its place and dock pin.

Use the search button or **Ctrl+K** to find a service by name, hostname, group or app package. **Enter** opens
the first match, **Ctrl+N** adds a service and **Ctrl+R** refreshes Home. Hold a service to copy or
share the URL, pin it next to your apps, or duplicate it as an editable draft. Service notes are
included in backups and are intended for operational hints. **Share status** in the Home menu
shares connectivity, VPN state and health-check counts.

An App marked **Needs VPN** connects through the selected provider before launch. If the
connection fails, Badboud opens the app and shows a short notice. Under **VPN & automation**,
enable **Turn on before opening web services** for the same connection check when opening links marked
**Needs VPN**. With **Suggest turning on VPN** enabled, an unreachable web service offers
**Turn on VPN and open** in its details. For self-signed HTTPS, inspect the presented fingerprint in the service sheet
and choose **Trust this certificate**. This grants trust to that service’s probes only.

## VPN providers

| Provider | Control | Setup |
| --- | --- | --- |
| Tailscale | Broadcast with a guided fallback | Install Tailscale and sign in |
| WireGuard | Broadcast with a guided fallback | Enter the tunnel name, allow remote control in WireGuard and grant tunnel control when requested |
| OpenVPN for Android | Guided activity | Select or enter a profile |
| OpenVPN Connect | Guided | Connect or disconnect in the provider app |
| Other VPN app | Guided | Choose an installed app or use Android VPN settings |
| No VPN | VPN controls hidden | Use public or local services directly |

Badboud observes the system VPN transport. Android can report a VPN established by another provider. Background requests that require user interaction open the provider through a notification. [Provider intents and behavior](docs/vpn-providers.md)

## Automation

Schedules run for every setup. Switching Home leaves the current VPN connected. Only the setup that owns or uniquely identifies the live VPN can turn it off. An enabled schedule can protect a session overnight. For example, turn on at 22:00 and turn off at 14:00 the next day. **Keep on for 30 min**, **Keep on for 1 h** and **Keep on for 2 h** each set a fixed turn-off time. The Quick Settings tile starts the 30-minute timer when off and turns the VPN off when on. Long-press for the other durations and automation settings.

In **Settings → VPN & automation → Turn off automatically**, **After leaving the app** counts time away from this setup. **When idle** counts time since you last used it or opened a service. **Ask before turning off** applies to both. Grant notifications for questions and guided actions. Exact-alarm access improves timing. With inexact alarms or Doze, Android can deliver an alarm late. Optional traffic activity uses whole-device counters.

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

Badboud allows cleartext HTTP so you can open and probe LAN services that have no HTTPS endpoint.

Badboud has no telemetry, ads or remote account. The app makes HTTP requests to the service, health, Flame and icon addresses you configure, including redirects and favicon links returned by those sites. On Android 17 and later, grant local network access for LAN endpoints.

Export or Share saves one dated JSON file with all setups, their services and VPN settings, app lock preferences, themes,
pins, schedules, probe thresholds and suggestion block list. It may contain private URLs and credentials.
Import previews the file and offers **Replace all**, **Merge** and, for single-setup backups,
**Add as new setup**. Merge matches setups by ID or name, keeps local settings and combines
links by URL and App services by package and profile. A personal copy and a work copy can
share the same server URL and remain distinct. Replace all can restore app lock after device authentication.

Usage history, probe samples and automation logs stay on the phone. Internal opens are retained for up
to 90 days or 5,000 events per setup. External app history requires separate Android usage access. Service quality
keeps the latest 50 probes per service. Disable probing for a setup in **Settings → Connection quality** or
individually in the service editor.

[Implementation notes and device checks](NOTES.md) · [MIT license](LICENSE)
