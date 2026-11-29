# Badboud — self-hosted dashboard with VPN on demand

A small native Android app that replaces a web dashboard (Flame/Homer style) for
people who self-host. It is generic: nothing about one homelab is hardcoded, and
it may become a public GitHub project.

Package id: `com.kyamoun.badboud`. Display name: `Badboud`.

## Problems it solves

1. A web dashboard hosted on the server is invisible when the server is
   unreachable (VPN off, no internet, server down). This app stores the links on
   the phone, so they are always visible, and it says *why* a service is
   unreachable.
2. Adding a link to Flame needs code/config. Here, adding or editing a link
   takes a few taps, or a "Share → Badboud" from any browser.
3. Keeping a VPN (Tailscale) always on slows the phone's internet. The app turns
   the VPN on only when it is needed and back off afterwards: on a schedule, or
   after a period with no activity.

Typical flow: open the app → see the services → the banner says "Server
unreachable · Turn on Tailscale" → one tap turns the VPN on → open Beszel → close
the app → 30 minutes later the VPN goes off in the background (or the app asks
first, in safe mode).

## Technology (lightweight, modern)

- Kotlin, Jetpack Compose with Material 3, single Activity. No Hilt/Dagger, no
  Retrofit, no Room, no image libraries, no Firebase or analytics. No network
  calls other than the ones the user configured.
- AGP 9.5.3 (built-in Kotlin support: do NOT apply `org.jetbrains.kotlin.android`;
  apply only `com.android.application`, plus
  `org.jetbrains.kotlin.plugin.compose` and
  `org.jetbrains.kotlin.plugin.serialization` at Kotlin 2.4.21), Gradle 9.9.3,
  version catalog `gradle/libs.versions.toml`, Compose BOM 2026.11.01, JDK 21
  toolchain. compileSdk/targetSdk 37, minSdk 26.
- Allowed dependencies: compose BOM (ui, material3, foundation, ui-tooling-preview,
  debug ui-tooling), activity-compose, lifecycle-runtime-compose,
  lifecycle-viewmodel-compose, kotlinx-serialization-json, kotlinx-coroutines-android,
  androidx.browser (Custom Tabs), core-ktx, junit4 for JVM tests,
  kotlinx-coroutines-test. Ask before adding anything else (write the reason in
  NOTES.md instead of adding it).
- HTTP with `HttpURLConnection` on `Dispatchers.IO`.
- Persistence: one JSON document (`config.json` in `filesDir`), written
  atomically (temp file + rename), serialized with kotlinx.serialization, with a
  `schemaVersion` field. The same format is used for export/import. Runtime state
  (last activity time, VPN session start, pending prompt) goes in a small
  separate `state.json` or SharedPreferences.
- Release build: R8 minify + shrinkResources on. Target APK < 4 MB.
- Do not add the Gradle wrapper jar or scripts. The maintainer generates them.
  Put `org.gradle.workers.max=2`, `org.gradle.jvmargs=-Xmx3g -XX:+UseParallelGC`,
  `org.gradle.caching=true`, `org.gradle.configuration-cache=true` and
  `android.useAndroidX=true` in `gradle.properties`.
- Release signing reads `BADBOUD_KEYSTORE`, `BADBOUD_KEYSTORE_PASSWORD`,
  `BADBOUD_KEY_ALIAS` and `BADBOUD_KEY_PASSWORD` from Gradle properties or the
  environment. When they are missing, the release build is unsigned (it must
  not fail). Never commit a keystore.

## Data model

```
Config {
  schemaVersion: Int = 1
  vpn: VpnConfig
  groups: List<Group>          // ordered, e.g. "Media", "Monitoring"
  services: List<Service>      // ordered within group
  checks: List<HealthCheck>    // 0..10
  appearance: Appearance
  automation: Automation
}
VpnConfig { required: Boolean, provider: VpnProviderId, tunnelName: String?,
            customPackage: String? }
Service { id, name, url, groupId?, iconUrl? (optional override),
          appPackage? (open this installed Android app instead of the URL when present),
          checkId? (which health check reflects this service),
          needsVpn: Boolean = true (false for public services) }
HealthCheck { id, name, url, timeoutMs = 4000, acceptStatus: "2xx-3xx" | "any" (default "2xx-3xx") }
Appearance { theme: ThemeId, layout: Grid|List|Compact, columns: 2..5 (grid),
             showGroups: Boolean, iconStyle: Favicon|Monogram }
Automation {
  schedules: List<VpnSchedule>          // e.g. ON 22:00, OFF 14:00, days of week
  idleOff: IdleOff { enabled, minutes: 30|60|120|custom, mode: Hard|Safe,
                     countDeviceTraffic: Boolean = false }
  suggestVpn: Boolean = true
}
VpnSchedule { id, action: On|Off, time: "HH:mm", days: Set<DayOfWeek>, enabled }
```

## Screens

1. **First run (setup)**: 4 short steps, each skippable, all editable later in
   Settings:
   1. VPN: "Do you need a VPN to reach your services?" → No / Yes → pick the
      provider (list below; installed apps first, detected via PackageManager).
      For WireGuard ask the tunnel name. For "Other app", pick from installed
      apps that are VPN apps if detectable, else any launchable app.
   2. Services: add manually, import from a Flame URL, import a JSON file, or
      skip. Pick the theme and layout with a live preview.
   3. Health checks: 0 to 10 URLs (suggest the first service URL as the first
      check). Allow skipping.
   4. Automation: idle-off (off/30 min/1 h/2 h, hard/safe) and optional
      schedules. Ask for notification and exact-alarm permission here, only if
      automation is turned on, with a one-line reason.
2. **Home**: the services (grid/list/compact, grouped or not), a slim status
   bar on top: the connectivity state + the health summary (e.g. `6/7`), and a
   VPN control (state + toggle + "on for 30 min" quick action). Pull to refresh
   runs the checks. Tap a service → open it (installed app if `appPackage`,
   else Custom Tab; long-press for open in browser / edit / copy URL / delete).
   Reorder by drag in edit mode. FAB or top-bar "+" to add.
   The banner logic (see Reachability) shows at most one banner with one action.
3. **Add/Edit service**: name, URL, group, needs VPN, health check link, Android
   app package (picker from installed apps), icon URL override. Fetch the
   page title/favicon to prefill the name when the URL is entered.
4. **Health checks**: list with last result, latency, last change time;
   add/edit/delete (max 10, disable "+" at 10).
5. **VPN & automation**: provider, test buttons ("Connect", "Disconnect" with a
   result), schedules list (add/edit/delete/enable), idle-off settings, a log of
   the last 50 automation events (time, action, result) — useful to debug
   "why did my VPN go off".
6. **Settings**: appearance (theme, layout, columns, groups, icons), backup
   (export/import JSON via SAF `CreateDocument`/`OpenDocument`, import from
   Flame), about (version, link to source).

Share target: `ACTION_SEND` with `text/plain` containing a URL opens Add service
prefilled.

## Reachability and the banner

Inputs: device network state (ConnectivityManager: validated internet yes/no,
VPN transport active yes/no), and health check results.

Run all checks in parallel when the app comes to the foreground, on pull to
refresh, 5 s after a VPN state change, and every 30 s while Home is visible.
No background polling of checks.

States and banner (one at a time, priority order):
- No network → "Offline" (no action).
- VPN required, VPN off, ≥1 check failing (or no checks configured and a
  service fails to open) → "Server unreachable · Turn on <Provider>" [Turn on].
  If `suggestVpn` and VPN is required and off, show the suggestion even before
  checks finish.
- VPN on, all checks failing → "VPN on, server not responding" [Retry].
- Some checks failing → "<n> service(s) down" (tap opens Health).
- All ok → no banner.

Per-service status dot: from its linked check (up/down/unknown).

## VPN control (the killer feature)

Interface:

```kotlin
interface VpnController {
  val id: VpnProviderId
  val displayName: String
  val packageName: String?
  fun isInstalled(ctx): Boolean
  val capability: Capability   // Direct (can toggle programmatically) | Guided (opens app/settings)
  suspend fun connect(ctx): Result     // Sent | NeedsUser(intent, message) | Failed(reason)
  suspend fun disconnect(ctx): Result
}
```

The VPN state is always read from the system, never assumed:
`ConnectivityManager` + `NetworkCapabilities.TRANSPORT_VPN` via a
`registerDefaultNetworkCallback`/`registerNetworkCallback` flow. After a connect
or disconnect, wait up to 10 s for the system state to change, then report
success or failure (and log it).

Built-in providers (verify behaviour defensively, and fall back to Guided):

- **Tailscale** (`com.tailscale.ipn`): explicit broadcast to component
  `com.tailscale.ipn/com.tailscale.ipn.IPNReceiver` with action
  `com.tailscale.ipn.CONNECT_VPN` / `com.tailscale.ipn.DISCONNECT_VPN`. Older
  builds used `com.tailscale.ipn.VPN_CONNECT` / `VPN_DISCONNECT`: if the state
  does not change within 10 s, send the alternate action once and wait again.
  If it still fails: Guided (launch Tailscale and say "Tap Connect in
  Tailscale").
- **WireGuard** (`com.wireguard.android`): broadcast
  `com.wireguard.android.action.SET_TUNNEL_UP` / `SET_TUNNEL_DOWN` with string
  extra `tunnel` = tunnel name, to package `com.wireguard.android`. Requires our
  manifest to declare `<uses-permission
  android:name="com.wireguard.android.permission.CONTROL_TUNNELS"/>` and the
  user to enable "Allow remote control apps" in WireGuard's advanced settings:
  explain that once in setup when the state does not change.
- **OpenVPN for Android** (`de.blinkt.openvpn`): activities
  `de.blinkt.openvpn.api.ConnectVPN` (string extra
  `de.blinkt.openvpn.api.profileName`) and `de.blinkt.openvpn.api.DisconnectVPN`.
  These are activities, so from the background they can only be offered through
  a notification action (Guided).
- **OpenVPN Connect** (`net.openvpn.openvpn`): Guided (launch the app).
- **Other app / any VPN**: Guided: launch the chosen package, or open
  `Settings.ACTION_VPN_SETTINGS`. Disconnect is Guided too.
- **None**: VPN features hidden.

Declare all known packages in `<queries>`.

Keep the provider list in one registry file so new providers are a single
class. Write each provider's intents and quirks in `docs/vpn-providers.md`.

### Automation engine

All automation is driven by `AlarmManager` alarms → a `BroadcastReceiver` →
`goAsync()` + a coroutine, with no permanent foreground service and no polling
loop. Use `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()`, else
`setAndAllowWhileIdle` (and show a one-line notice in automation settings that
times may drift by a few minutes). Reschedule everything on `BOOT_COMPLETED`,
`MY_PACKAGE_REPLACED`, `TIME_SET`/`TIMEZONE_CHANGED`, and whenever the config
changes.

- **Schedules**: at each enabled schedule time, connect or disconnect. A
  schedule ON starts a "scheduled session": idle-off does not turn the VPN off
  until the next schedule OFF (the Immich night backup use case: ON 22:00, OFF
  14:00).
- **Idle-off**: activity = (a) the app is in the foreground, (b) the user
  opened a service from the app, (c) optionally (`countDeviceTraffic`)
  device-wide traffic from `TrafficStats.getTotalRxBytes/TxBytes` above
  ~200 KB/min since the last check. Third-party apps' traffic cannot be read
  per app on modern Android; say so in the setting's one-line description. When
  the VPN is on and was turned on by us or is on while idle-off is enabled,
  schedule an alarm at lastActivity + idleMinutes. When it fires:
  - recompute. If there was activity since, re-arm.
  - Hard: disconnect, log it, post a quiet notification "VPN turned off after
    30 min idle" with [Turn on again].
  - Safe: post a notification "Turn off VPN? Idle for 30 min" with actions
    [Turn off] [Keep 30 min]. Do not turn off without an answer. If not
    answered, ask again after another idle period (no stacking: replace the
    same notification id).
  - Skip it all while a scheduled session is active.
- **Quick timers**: "on for 30 min / 1 h / 2 h" from Home, the notification and
  a Quick Settings tile: connect now, arm a hard off at the end regardless of
  activity.
- **Quick Settings tile** (`TileService`): shows the VPN state. Tap toggles.
  Long-press opens the VPN & automation screen.
- Log each automation event (trigger, action, result, latency) to a ring buffer
  of 50 entries in state storage.

Notifications: one channel "VPN automation" (default importance), one channel
"Service alerts" (reserved, unused for now). Request `POST_NOTIFICATIONS` on
API 33+ only when automation is enabled.

## Flame import

Input: base URL of a Flame instance. GET `<base>/api/apps` and
`<base>/api/categories` (public, unauthenticated; JSON `{ success, data: [...] }`).
Apps → services (name, url; ignore MDI icon names, use favicons). Categories →
groups, and their bookmarks → services in that group. Show a preview list with
checkboxes before importing; dedupe by URL. If the Flame instance is
unreachable, say so (likely VPN off) and offer [Turn on VPN].

## Icons

Fetch and cache favicons on disk (`cacheDir/icons/<sha1(host)>.png`): try
`<origin>/apple-touch-icon.png`, then `<link rel=icon>` from the page HTML,
then `<origin>/favicon.ico`; decode with `BitmapFactory` (skip SVG); max 64 KB,
4 s timeout. Fall back to a monogram (first letter on a tinted square). Do not
retry a failed fetch more than once per day.

## Design

Internal-tool feel, no "AI slop":
- No helper paragraphs, captions or marketing copy. Field labels only.
  Sentence case. No uppercase tracked eyebrows, no emoji, no pill chips
  everywhere, no gradient heroes.
- Never use green or teal anywhere, including status. Up = cobalt `#2D5BE3`
  (default accent), down = red `#D14343`, unknown = neutral grey, degraded =
  amber `#C98A1B`.
- Font: Geist (sans) and Geist Mono for URLs/latency/numbers, bundled in
  `res/font/` (the maintainer adds the TTFs: reference
  `R.font.geist_regular`, `geist_medium`, `geist_semibold`,
  `geist_mono_regular`; keep a fallback to `FontFamily.Default` behind one
  `Typography` definition so a missing font is a one-line change).
- 4 dp spacing grid, weights 400–600, line icons (Material Symbols outlined via
  `material-icons-core` only, or simple vector drawables; do not pull
  material-icons-extended), tabular figures for numbers.
- Themes (`ThemeId`): Graphite (dark, default), Paper (light), Ink (pure black
  OLED), Slate (dark blue-grey), Sand (warm light), System (follows the system
  light/dark using Graphite/Paper). Each theme defines background, surface,
  surfaceVariant, outline, text, textMuted, accent. Accent is user-selectable
  from: Cobalt (default), Indigo, Amber, Rose, Graphite. No green options.
- Edge-to-edge, predictive back, large-screen friendly (grid columns adapt).

## Quality

- JVM unit tests (no device needed) for: schedule next-trigger computation
  (days of week, DST change, time-zone change, overnight ranges), idle-off
  decision logic (pure function: inputs → Disarm | Rearm(at) | Prompt | TurnOff),
  banner state selection, Flame JSON mapping, config JSON round-trip and
  migration from schemaVersion 1, health status parsing.
- Keep Android-free logic in pure Kotlin classes (`domain/`) so it is testable.
- Lint must pass with no errors (`./gradlew lintRelease`).
- Strings in `strings.xml` (English only for now).
- README.md: what it does, screenshots placeholder, supported VPN providers
  table, build instructions, privacy statement (no telemetry, only calls the URLs
  you configure), license MIT.
- Write `NOTES.md` with anything that could not be done, any assumptions, and
  anything the maintainer must verify on a real device.

## Package layout

```
app/src/main/java/com/kyamoun/badboud/
  MainActivity.kt, BadboudApp.kt (Application: simple service locator)
  domain/      pure Kotlin: model, schedule math, idle policy, banner logic, flame mapping
  data/        ConfigStore, StateStore, HealthChecker, FaviconCache, FlameImporter
  vpn/         VpnController, providers/*, VpnStateMonitor, VpnRegistry
  automation/  AlarmScheduler, AutomationReceiver, BootReceiver, NotificationHelper, VpnTileService
  ui/          theme/, home/, setup/, service/, health/, automation/, settings/, components/
```
