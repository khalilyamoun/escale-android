# Escale — self-hosted dashboard with VPN on demand

A small native Android app that replaces a web dashboard (Flame/Homer style) for
people who self-host. It is generic: nothing about one homelab is hardcoded, and
the source is intended for public distribution under the GNU GPL v3.0 or later.

Package id: `com.kyamoun.escale`. Display name: `Escale`.

## Problems it solves

1. A web dashboard hosted on the server is invisible when the server is
   unreachable (VPN off, no internet, server down). This app stores the links on
   the phone, so they are always visible, and it says *why* a service is
   unreachable.
2. Adding a link to Flame needs code/config. Here, adding or editing a link
   takes a few taps, or a "Share → Escale" from any browser.
3. Keeping a VPN (Tailscale) always on slows the phone's internet. The app turns
   the VPN on only when it is needed and back off afterwards: on a schedule, or
   after a period with no activity.

Typical flow: open the app → see the services → the banner says "Server
unreachable · Turn on Tailscale" → one tap turns the VPN on → open Beszel → close
the app → 30 minutes later the VPN goes off in the background (or the app asks
first, if “Ask before turning off” is enabled).

## Technology (lightweight, modern)

- Kotlin, Jetpack Compose with Material 3, one Compose dashboard shared by the regular activity and home activity. No Hilt/Dagger, no
  Retrofit, no Room, no image libraries, no Firebase or analytics. No network
  calls other than the ones the user configured.
- AGP 9.5.3 (built-in Kotlin support: do NOT apply `org.jetbrains.kotlin.android`;
  apply only `com.android.application`, plus
  `org.jetbrains.kotlin.plugin.compose` and
  `org.jetbrains.kotlin.plugin.serialization` at Kotlin 2.4.21), Gradle 9.9.3,
  version catalog `gradle/libs.versions.toml`, Compose BOM 2026.11.01, JDK 21
  toolchain. compileSdk 37.2 (minor API 2), targetSdk 37, minSdk 26.
- Allowed dependencies: compose BOM (ui, material3, foundation, ui-tooling-preview,
  debug ui-tooling), activity-compose, lifecycle-runtime-compose,
  lifecycle-viewmodel-compose, kotlinx-serialization-json, kotlinx-coroutines-android,
  androidx.browser (Custom Tabs), androidx.biometric 1.1.0, core-ktx, junit4 for JVM tests,
  kotlinx-coroutines-test. Ask before adding anything else (write the reason in
  docs/development-notes.md instead of adding it).
- HTTP with `HttpURLConnection` on `Dispatchers.IO`.
- Persistence: one JSON document (`config.json` in `filesDir`), written
  atomically (temp file + rename), serialized with kotlinx.serialization, with a
  `schemaVersion` field. The same format is used for export/import. Runtime state
  (last activity time, VPN session start, pending prompt) goes in a small
  separate `state.json` or SharedPreferences.
- Release build: R8 minify + shrinkResources on. Target APK < 4 MB.
- Maintainers generate and commit the Gradle 9.9.3 wrapper and pin the distribution checksum.
  Put `org.gradle.workers.max=2`, `org.gradle.jvmargs=-Xmx3g -XX:+UseParallelGC`,
  `org.gradle.caching=true`, `org.gradle.configuration-cache=true` and
  `android.useAndroidX=true` in `gradle.properties`.
- Release signing reads `ESCALE_KEYSTORE`, `ESCALE_KEYSTORE_PASSWORD`,
  `ESCALE_KEY_ALIAS` and `ESCALE_KEY_PASSWORD` from Gradle properties or the
  environment. When they are missing, the release build is unsigned (it must
  not fail). Never commit a keystore.

## Data model

```
Config {
  schemaVersion: Int = 4
  activeSetupId: String
  setups: List<Setup>          // 1..10, in switcher order
  appearance: Appearance
  security: AppLock { enabled, afterMinutes: 0|1|5|15, hideWidgetServiceNames: Boolean = false }
  launcher: LauncherOptions { hideStatusBar, immersive, showWallpaper }
  pinnedApps: List<PinnedApp { packageName, className, profileSerial }>
  privacy: UsagePreferences { includeExternal, blocked: Set<app keys> }
}
Setup {
  id, name                     // unique IDs and nonblank, case-insensitively unique names
  vpn: VpnConfig
  groups: List<Group>
  services: List<Service>
  checks: List<HealthCheck>    // 0..10 per setup
  dockOrder: ordered list of typed app and service IDs
  automation: Automation
  connectionQuality: QualitySettings { enabled, slowMs = 1000 }
  blockedServices: Set<service ID>
}
VpnConfig { required: Boolean, provider: VpnProviderId, tunnelName: String?,
            customPackage: String?, connectBeforeOpen: Boolean = false, openDirectly: Boolean = true }
Service { id, name, kind: Link | App = Link, url (required for Link, optional for App),
          groupId?, iconUrl? (link icon override),
          appPackage? (required for App, optional legacy launch override for Link),
          appUserSerial?: Long (null selects the current Android user),
          checkId? (which health check reflects this service),
          needsVpn: Boolean = true, probeEnabled: Boolean = true,
          probeCertificate?: { origin, sha256, serviceOrigin }, notes: String = "" }
HealthCheck { id, name, url, timeoutMs = 4000, acceptStatus: "2xx-3xx" | "any" (default "2xx-3xx") }
Appearance { appIcon: Doorway | Mooring | Waypoint | Landing | Pixel = Doorway, selectedThemeId, customThemes: List<Theme>, showGroups,
             layoutOverride?, columnsOverride?, iconStyleOverride? }
Theme { id, name, isDark, colors, shape: { cornerRadiusDp: 0..20 },
        density: Comfortable|Compact, fontFamily: Geist|System|GeistMono,
        iconStyle: Favicon|Monogram|MonogramOutline|FaviconTinted,
        iconShape: Square|Rounded|Circle|None, layout: Grid|List|Compact,
        columns: 2..5, suggestions: { position: Off|Top|AboveDock (legacy),
        count: 3..6, showTitle }, baseThemeId? }
Automation {
  schedules: List<VpnSchedule>          // e.g. ON 22:00, OFF 14:00, days of week
  idleOff: IdleOff { enabled, minutes: 30|60|120|custom,
                     countDeviceTraffic: Boolean = false }
  afterLeave: LeaveOff { seconds: null|0|30|60|300|600 = null (off) }
  askBeforeTurningOff: Boolean = false  // idle and leave only
  suggestVpn: Boolean = true
}
VpnSchedule { id, action: On|Off, time: "HH:mm", days: Set<DayOfWeek>, enabled }
```

## Screens

1. **First run.** Three swipeable slides introduce the offline directory, VPN on demand and privacy.
   Skip and Start lead to the first setup step. Next, Back and page dots support navigation.
   The slide text and controls scroll together at large type sizes or in a short window. The privacy slide
   explains network operations and manual export. Five skippable setup steps follow. All are editable in Settings:
   1. Name the first setup (default “Home”). Explain that a setup keeps its own services and VPN.
      Give a home lab and a work example. Further setups are optional and available from the title on Home.
   2. Connection uses the same **VPN app** choice as Add setup and VPN & automation.
      Choose **No VPN** for direct access. WireGuard has a tunnel name, OpenVPN for Android
      a profile name, and Other VPN app an installed app or Android VPN settings.
   3. Services: add manually, import from a dashboard (Flame, Homepage, Dashy, Homer, Heimdall, Glance, Homarr 0.x or a bookmarks file), import a JSON file, or
      skip. Pick the theme and layout with a live preview.
   4. Health checks: 0 to 10 URLs (suggest the first service URL as the first
      check). Allow skipping.
   5. Automation reuses the per-setup automatic turn-off and schedule controls. Show
      relevant notification and alarm permission hints when the user enables automation.
2. **Home**: the services (grid/list/compact, grouped or not), a slim status
   bar on top: the connection only when it has a problem (red Offline, amber No internet access; nothing
   while online) + the health summary (e.g. `6/7`, hidden with no checks; the bar is hidden when neither shows), and a
   VPN control with its state, Turn on or Turn off, and a fixed-duration timer menu.
   The active setup name and chevron at top left open a switcher, including on a single-setup install.
   Each row shows its name, provider and service count. A check marks the active setup. Add opens
   the name and VPN form, with an optional copy or export-file source. Manage and Settings → Setups
   support selecting, renaming, ordering, duplicating and deleting with named confirmation. The last setup
   stays available. A copy receives fresh setup, service, group, check and schedule IDs and starts with
   empty local history. Switching closes directory overlays, starts at the top and refreshes the new
   setup’s checks and probes. Pull to refresh
   runs the checks. A tap opens a link in a Custom Tab or its configured native app.
   An App service launches its installed app in the selected profile.
   Search matches service names, hosts, groups and App package names. Ctrl+K opens search, Ctrl+N adds a service,
   and Ctrl+R refreshes. Enter opens the first search result. Share status copies the
   network, VPN and check counts into the Android sharesheet. Reorder by drag in edit mode. FAB or top-bar "+" to add.
   The banner logic (see Reachability) shows at most one banner with one action.
3. **Add/Edit service**: choose Link or App. Links support a URL, title/favicon lookup
   and icon override. For App, search launchable apps across accessible profiles,
   with badged icons. The selection supplies the name and icon. A reachability URL
   is optional and used only for probes. Both kinds support a group, Needs VPN
   (on by default), a linked health check and notes. Changing kind in the editor
   preserves the service ID, order, pins and usage. “Add to services” in the unlocked
   app drawer starts an App draft. A shared URL starts a Link draft.
4. **Health checks**: list with last result, latency, last change time;
   add/edit/delete (max 10, disable "+" at 10).
5. **VPN & automation** configures the active setup. Home, Settings and a long press on the
   Quick Settings tile open the same page. With multiple setups the title names the active one. Connection selects the VPN app and tunnel or profile.
   When opening services holds **Turn on before opening web services**, **Skip it when reachable** and **Suggest turning on VPN**.
   **Skip it when reachable** (on by default, active only with the first switch) first asks whether the web service
   answers without the VPN. A probe sample from the last minute on the same route without a VPN that answered opens
   it directly; one that failed in the last five minutes goes straight to the VPN; otherwise Escale sends one HEAD
   request with a 1.2 s budget, outside the probe history. An answer counts only below 500, and a plain HTTP answer
   only on a network Android has validated, so a captive portal cannot stand in for the service. App services and
   the explicit **Turn on and open** action always use the VPN.
   **Turn off automatically** contains the independent leave and idle delays, optional phone
   traffic counting, and one **Ask before turning off** switch. **Schedules** lists recurring
   actions and an overnight example. Manual actions and quick timers act on the current session.
   The log keeps the last 50 events with setup, trigger, action and result.
6. **Settings**: appearance (theme, layout, columns, groups, icons), backup
   (export/import JSON via SAF `CreateDocument`/`OpenDocument`, import from
   Flame), about (version, link to source).

### App icon

Settings → Appearance → App icon previews Doorway, Mooring, Waypoint, Landing and Pixel.
Doorway is the install default and supplies the in-app, notification and Quick Settings marks.
Each launcher alias has an adaptive foreground inside the centered 66 dp circle on a 108 dp layer,
a background and an Android 13 monochrome layer. A switch changes only the launcher aliases.
Exactly one launcher entry is enabled after each selection and on restoration after a package update.
The optional HOME role has its own stable component. Widget actions and share targets use permanent
activity components. A launcher can take a few seconds to refresh or remove an existing home-screen shortcut.
The icon belongs to the device appearance settings. Importing a JSON file previews the choice and
requires confirmation to change it. A setup-only import preserves the current icon.

### Share a service

Escale accepts `ACTION_SEND` with `text/plain`. On Android 10 and later it also publishes up to
four Direct Share shortcuts named “Add to ‹setup›”. Each carries a stable setup ID. The active
setup ranks first, followed by recently visited setups, then the order in Settings. Android
controls which suggestions appear. Adding, renaming or deleting a setup updates the shortcuts.

Sharing opens Add service on the Web service tab, with the keyboard in Name. A plain share
uses the active setup. A shortcut selects its setup, falling back to the active setup if it was
deleted. The editor offers a setup picker when there are several. It reads shared text, subject
and title, takes the first usable HTTP or HTTPS link, and accepts bare hosts such as
`photos.lan` and `192.168.1.20:3000`. An omitted scheme defaults to HTTPS and stays editable.
Unusable text and unsupported schemes stay in the URL field with its format error. Each input
is read up to 8,192 UTF-16 units without splitting a Unicode character. A clipped link requires correction.

Name comes from a supplied subject or title, a short title before the link, or the page title.
Typing a name takes precedence over a pending page-title fetch. If a Web service in the selected
setup has the same normalized URL, the editor offers Open, Edit existing and Add anyway.
Open uses the setup’s usual VPN and launch rules. Save selects the destination setup, scrolls
Home to the saved service and briefly highlights it. Cancel returns to the sender and closes a
dashboard task started solely for sharing when Escale is not the default Home app.

App lock gates the editor and unfinished onboarding takes precedence. Once both are complete
the pending share opens automatically. The task retains the parsed draft, selected setup and form
edits across activity recreation, including a system-initiated process restart.

## Reachability and the banner

Inputs: device network state (ConnectivityManager: validated internet yes/no,
VPN transport active yes/no), and health check results.

Run all checks in parallel when the app comes to the foreground, on pull to
refresh, 5 s after a VPN state change, and every 30 s while Home is visible.
No background polling of checks.

States and banner (one at a time, priority order):
- No network → "Offline" (no action).
- With a VPN configured and off, **Suggest turning on VPN** offers Turn on when a health
  check fails or a service marked Needs VPN fails to open. Pending checks alone are silent.
  With suggestions disabled, Home still reports failed checks and offers manual VPN control.
- VPN on, all checks failing → "VPN on, server not responding" [Retry].
- Some checks failing → "<n> service(s) down" (tap opens Health).
- All ok → no banner.

The service's own probe supplies its status mark (see Service status). For an App with only a linked
check, the check supplies it. An App with neither has no mark. Linked
checks appear in service details and contribute to the dashboard banner.

## Service details

Holding a service opens its icon, copyable URL, quality status and measurement history. The sheet
includes its group, linked check, VPN requirement, current VPN, recorded opens in the retained
90-day window and most recent open. Actions include browser or native launches, sharing, pinning
to Pinned, moving, blocking suggestions and deletion with Undo. A failed VPN-only service
can offer **Turn on VPN and open** when suggestions are enabled. When an ordinary open would
already request the VPN, the details sheet shows that action once. An App service that usually opens
directly can also be opened with the setup’s VPN as a one-time choice. Escale waits for Android to report an active VPN before launching.

App services use the launcher's cached, profile-badged icon in the directory, Pinned row and
suggestions. A small VPN glyph marks apps that need the VPN. Opening one requests the
configured VPN whenever its tunnel is unverified, including when **Turn on before opening web services**
is off. The existing direct and guided flows verify the selected tunnel. On failure,
the app launches with a short notice. A successful launch records service usage and idle
activity. Apps without Needs VPN open directly. App details show the package, version,
profile, VPN requirement and current state, optional diagnostics, usage and actions for
opening, connecting, app info, editing, moving, pinning, suggestions and removal.

Missing or disabled apps stay in place, dimmed and labeled “Not installed”. Tapping
offers Install (Android marketplace with Play web fallback) or Remove. Package callbacks
restore the entry after reinstallation. A paused work profile gets “Work apps paused”.
Tapping asks Android to resume it on API 28+ where allowed. Service editing and launching
stay behind the dashboard's app lock, including in Home mode.

## Local authentication

Once per lock event the focused dashboard presents system authentication after drawing a frame
with the activity resumed. Cancellation leaves a manual Unlock action. Rotation retains the
authentication request. Biometric lockout offers the system credential when available. The
launcher keeps Apps, phone and emergency access public and prompts when a protected area opens.

## VPN control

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
- **No VPN** hides the setup’s VPN controls and disables its automatic actions.

Declare all known packages in `<queries>`.

Keep the provider list in one registry file so new providers are a single
class. Write each provider's intents and quirks in `docs/vpn-providers.md`.

### Automation engine

Every setup has a schedule calendar. Android supplies one VPN network at a time. The engine
records the owning setup, provider, tunnel and network handle independently of the Home selection.

- Background ON may start a free VPN or maintain its own session. It skips another setup’s
  active or pending connection. Simultaneous ON occurrences use the saved setup order.
  A skipped occurrence is logged and the next occurrence keeps its usual time.
- OFF, idle, leave and quick expiry act only on a matching session. A manual Turn on request can
  use an unattributed VPN. If another setup owns the live VPN or has a pending command, the
  request names that setup. Finish its request and disconnect there before connecting from
  the other setup. An external VPN is eligible for automatic control only when the app can identify
  exactly one matching setup. A named tunnel needs verification. The app cannot select a Tailscale tailnet.
- Switching Home leaves the VPN connected. Leaving its owner’s dashboard starts the configured
  leave countdown, including when switching to another setup. Returning to the owner cancels it.
  A scheduled session or quick timer protects against idle and leave actions, as does snoozing the idle prompt for 30 minutes. A new VPN network invalidates the old timers and prompts.
- Automation log entries retain the setup name at the time of the event. The tile identifies the
  active setup and uses that setup for its action, including after authentication.

All automation is driven by `AlarmManager` alarms → a `BroadcastReceiver` →
`goAsync()` + a coroutine, with no permanent foreground service and no polling
loop. Use `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()`, else
`setAndAllowWhileIdle` (and show a one-line notice in automation settings that
times may drift by a few minutes). Reschedule everything on `BOOT_COMPLETED`,
`MY_PACKAGE_REPLACED`, `TIME_SET`/`TIMEZONE_CHANGED`, and whenever the config
changes.

- **Schedules** turn the VPN on or off at the selected local time on the chosen days.
  For example, turn on at 22:00 and turn off at 14:00 the next day. A scheduled session
  protects the connection from idle and leave timers until its scheduled turn-off.
- **When idle** measures time since the owning setup was last on screen or one of its services
  opened. **Count phone traffic as activity** optionally also resets idle after at least
  200 KiB/min across all apps, measured with Android’s device-wide traffic counters.
  Escale cannot measure individual apps’ tunnel traffic. The alarm rechecks activity at expiry.
- **After leaving the app** counts time away from the owning setup. Choices are Off, Immediately,
  30 s, 1 min, 5 min and 10 min. Switching setups, screen-off, leaving for a native app or
  closing Escale starts the countdown. Returning cancels it. Rotation and theme changes
  preserve the visit. A Custom Tab with visibility callbacks extends the visit until the tab hides.
  An app service that needs the VPN, opened from Escale on the owning setup's live tunnel, also
  extends the visit: Android does not report when the user leaves another app, so the visit lasts
  until Escale is visible again or the screen turns off, and the countdown starts then. A silent
  notification, **VPN stays on for <app>**, offers **Turn off**. Screen-off is heard only while the
  process runs; after process death the notification remains the way out. With Usage access granted, an
  alarm every 20 s reads Android's foreground events on the device: the first other app (not Escale) in
  front after the visited app, or the app stopping, with no return since and lasting 10 s, ends the visit,
  and the leave countdown starts from that moment. VPN & automation offers **Notice when you leave apps**
  when the setup has an App service that needs the VPN and access is missing. Apps opened from the
  Pinned row or app drawer are not services and do not extend the visit.
  The departure and network handle survive process death. A reboot or replaced VPN ends the cycle.
- **Ask before turning off** applies to both idle and leave. Off requests turn-off immediately at
  expiry, through the provider’s guided action when necessary. On waits for an affirmative
  notification reply. If notifications are unavailable the VPN stays on. The idle prompt offers
  **Turn off** and **Ask again in 30 min**. Snoozing protects the VPN against both triggers for
  30 minutes. An unanswered idle prompt can repeat after the next idle period. The leave prompt
  offers **Turn off** and **Keep on** once per departure. Keeping it on ends that departure’s timer.
  Both triggers check the current owner and network before acting.
- **Keep on for 30 min**, **Keep on for 1 h** and **Keep on for 2 h** are the same fixed timers
  on Home, in VPN & automation and in the status notification. They turn on the VPN if necessary
  and request turn-off at expiry. They and scheduled turn-offs use their own explicit deadlines
  regardless of the idle/leave confirmation setting.
- **Turn on for backups** (Off, 30 min, 1 h, 2 h; Tailscale and WireGuard only) lets photo and
  file backup apps reach the server without the VPN staying on all day. A periodic JobScheduler
  job runs at most once a day when the phone is charging, on an unmetered network, idle and not
  low on battery. Charging keeps Doze away, so backup apps can upload. The job turns the VPN on
  with the same fixed timer as **Keep on**, which turns it off at expiry. It prefers the active
  setup, then setup order. It does nothing when any VPN is already on or a command is in flight,
  and skips a VPN app that would need a tap (for example WireGuard without its tunnel or
  permission). Both cases are logged. The job is scheduled only while a setup has the option on,
  and an existing job is left alone so its period is not restarted.
- The **Quick Settings tile** identifies the active setup. Tapping while off starts **Keep on
  for 30 min**. Tapping while on requests **Turn off**. Long-press opens VPN & automation.
- Log each automation event (trigger, action, result, latency) to a ring buffer
  of 50 entries in state storage.

Notifications: one channel "VPN automation" (default importance), one channel
"Service alerts" (reserved, unused for now). Request `POST_NOTIFICATIONS` on
API 33+ from the notification permission row. Alarm access controls delivery precision.
WireGuard tunnel control is requested separately for the named tunnel.

## Configuration backup

Settings offers Export, Share and Import. Export and Share produce the same UTF-8 document named
`escale-config-YYYY-MM-DD.json`. The document contains all ordered lists and settings, including
full custom themes, selected theme, VPN, schedules, checks, app lock, pin identities, probe thresholds,
certificate pins, service notes and suggestion exclusions. Share uses a read-only temporary grant on a cache FileProvider URI.

Import validates the document and previews setups, services, checks and custom themes. Replace all
restores the config. The device keeps its app icon unless the user enables the icon switch in the
restore preview and confirms Replace all. Older files without an explicit icon retain the local choice.
Enabling app lock through restore requires local authentication.
Merge matches setups by ID, then by case-insensitive name. It appends unmatched setups within
the ten-setup limit. Within a match, it preserves the local VPN, timers, thresholds and order, appends links by unique URL and App
services by package and profile serial, combines pins and
schedules, and resolves incoming group/check references. Up to ten checks fit. Matching custom
theme IDs retain their local definition and incoming name collisions receive a numeric suffix.
Add as new setup is available for a single-setup document, including a migrated backup. It
creates fresh IDs and preserves device settings. A schema 1 or 2 document becomes one setup
named “Home” with the legacy IDs, order and settings. Schema 4 migrates each setup in schemas
1–3 independently. **Ask before turning off** becomes true if an enabled idle or leave trigger
used Safe. With an omitted mode, legacy idle used Safe and leave used Hard. A disabled trigger
does not contribute. Both enabled triggers then follow the shared choice. Exports write schema 4
and omit the two former mode fields. The active setup ID must exist. Appearance,
app lock, launcher preferences, app pins and privacy controls are shared across setups.
All setups and device settings travel in one document. Probes, usage events, VPN runtime state, OS roles and permission grants
stay on the device. A malformed local config is archived as `config.corrupt-<time>.json` and starts empty.

## Home screen widgets

Each launcher widget is bound to a setup by ID. Adding one opens its configuration.
Android 12 and later also offer reconfiguration from the launcher. Settings → Widgets and
the optional Add a widget row at the end of onboarding support pinning on compatible launchers.

| Widget | Default size | Contents and actions |
| --- | --- | --- |
| VPN switch | 1 × 1 | Tap to change the bound setup’s VPN. The whole widget fills with the theme accent while the VPN is on. Wider sizes show its setup and provider, or the error hint. |
| Services | 3 × 3 | Scroll through all services, one group or a selection. The header names the setup and holds a VPN button. |
| Status | 3 × 2 | Answering count as the main figure (services waiting for the VPN are left out), then which services are down or slow by name, health checks up (only when the setup has checks) and last check time. Short sizes keep the figure and the check time. Tap to refresh this setup, at most once a minute across its Status widgets. |
| Single service | 1 × 1 | Open one Link or App service. Its icon and quality indicator follow the setup’s service configuration. Wider sizes add the setup name. |
| VPN timers | 3 × 2 | Next enabled schedule, active timer deadlines in local time, and buttons for 30 minutes, one hour or turning off. Shorter sizes drop the deadlines, then the schedule. |

Widgets use the selected theme’s surface, raised, text, accent and quality colors, the system
widget corner radius on Android 12 and later, and 48 dp touch targets. Each service’s status
is a badge on its icon with the same dot, half dot, cross and ring as in the app, so it never depends on color alone. App icons show as installed. Favicons, monograms and
hidden entries sit on a raised tile. A button that cannot act is faded and has no tap action.
Android 12 and later choose a layout per size from the launcher. Older launchers use the
reported portrait and landscape sizes. `WidgetFaces.kt` holds the layouts and takes finished
strings, so `WidgetScreenshots` can render every widget without the app's state.

Opening a service goes through the unlocked dashboard and its usual connect-before-open,
Android profile and missing-app handling. The device-wide widget privacy switch replaces
service names and identifying icons with generic entries whenever app lock is enabled.
Deleting a selected setup, group or service gives the affected widget a tap-to-choose action.
Renames follow the stored IDs. Launcher instance IDs and bindings stay on the device.

VPN widgets use the automation engine’s owner, provider, tunnel and network-handle checks.
A widget cannot take over another setup’s pending command or disconnect an unowned connection.
The widget identifies the owner when known. Pending changes carry a verification deadline
and suppress duplicate commands. A timeout shows the observed connection state and a hint.
Guided providers, permission prompts and app lock use a direct activity tap. Background
commands use a broadcast and the same verification alarm as Home and Quick Settings.

Widget views update on live VPN changes, automation, setup edits, measurements, theme changes,
boot and package replacement. Android can also redraw them every 30 minutes. Redrawing reads
cached results. Network checks run on an explicit Status refresh or through existing dashboard
monitoring. Countdown displays use local deadline times, including the next day when applicable.

## Home screen shortcuts

A service's sheet offers **Add to home screen** when the launcher supports pinned shortcuts. App services
and web services with an http(s) address qualify. Android's own prompt places a shortcut with the service
name and its icon: an app's real icon (adaptive icons go in full bleed, so the launcher masks them to the
usual shape), or for a web service the stored favicon centred on white, else its first letter on grey,
as Chrome draws a site without its own icon. Creating it never fetches anything. It belongs to the setup that holds the service,
whichever setup is active when it is tapped.

The shortcut starts a private, translucent activity with Escale's identity, so no other app can start it.
- If the service does not need the VPN, or the setup's own VPN is already on, it opens at once and
  nothing is drawn. A web service also opens at once when **Open directly** finds it answering on this
  network, by the same check as Home.
- A web service opens in a Custom Tab in its own task, as a launcher opens an app. Its tab session
  reports when the tab is shown and hidden, so leaving the tab starts the setup's leave timer.
- Otherwise the activity fades in a starting screen: the app's icon at the window's centre, "Turning on the
  VPN" and a progress line. A silent notification, **Turning on VPN for <app>**, shares the app visit's ID,
  so **VPN stays on for <app>** replaces it in place. The app opens once the tunnel is verified, and the
  setup's leave rule turns the VPN off after the user leaves it.
- A VPN app that needs a tap (guided) opens its own screen; the app opens when the user comes back with
  the tunnel up. Failure or a guided wait offers **Open anyway** and **Cancel**.
- Cancel, Back, or going Home while connecting never opens the app later. If this shortcut turned the VPN
  on, it is turned off again once it comes up (within 15 s).
- App lock asks for Android's own credential prompt first. A missing app or a removed service shows a
  short message. Removing the service disables the pinned shortcut ("Removed from Escale"); renaming it
  renames the shortcut, and a new launcher icon choice moves the shortcut to that entry.
- Opening an app from the app drawer, Recents or its own notifications still bypasses Escale.

## Home screen role

The optional HOME alias is disabled on install. Settings → Launcher enables it and opens the Android
home-role chooser on API 29+, or home settings on API 26–28. The page shows the actual default. Regular
launcher, share and tile entry points use the ordinary dashboard task. The home task is singleTask,
excluded from Recents, and handles repeated Home by closing overlays and returning to the top.
Back from its root keeps Home visible. Edge-to-edge, status-bar hiding, immersive mode with transient
bars and wallpaper are available. App lock protects the directory, VPN controls and settings.
The home host always offers Apps, phone and emergency access while locked.

The app drawer uses LauncherApps and the profiles Android makes accessible to the current launcher.
It searches labels and packages, launches the first match on Enter, and loads badged icons on demand.
Holding an app shows its version, install and update dates, readable APK size and last recorded use
where Android exposes them. The public locked drawer hides usage and pin controls.
Package and profile callbacks update the inventory. App info and uninstall go through Android. The
Pinned row (stored as `dockOrder`) mixes service IDs with app components and profile serials in one saved order.
It sits at the top of Home without a heading, above suggestions and the groups. No broad package-visibility permission is used.

## Usage suggestions

**Show suggestions** (Settings and Appearance) shows or hides the row under Pinned. Until it is set,
it follows the theme's older placement field (Off hides; Top and AboveDock show). Each theme controls
a count of 3–6 and an optional heading. Graphite starts with four suggestions. Each successful service or app open records its
identity, setup ID, local hour, weekday, timestamp, VPN state and network transport. Each setup
retains up to 5,000 events over 90 days and ranks only its own history. External events use the active
setup’s collection interval. Clear history in Privacy clears every setup. Privacy can clear history or request special access for
external foreground app events. Android supplies timestamps for external events but no historical
network route. Access can be denied or revoked at any time.

Ranking uses seven-day half-life decay, circular hour distance, weekday/weekend match and network/VPN
context. The first nine events use recency. Eligible items must still exist. Suggestions exclude
pinned services and apps. Long-pressing a suggestion offers “Don't suggest.” Rankings refresh on resume and every
15 minutes while visible. Inventory changes, blocks and user edits update eligibility immediately.

## Reordering

Edit or hold empty space to enter edit mode. Holding an item and releasing opens its menu. Moving after
the hold lifts the item. Home supports all three layouts, drops on group headers including empty groups,
and moves within and across groups. Groups, pinned items, checks and schedules also support reordering.
Drag provides haptic feedback, slot animations and edge scrolling. Menu and TalkBack move actions
provide precise alternatives. Cross-group moves and group reordering offer Undo. Each slot change updates the layout immediately. The completed drag is saved in a single atomic write.

## Service status

Every status mark (Home, search, suggestions, the service sheet, health checks and widgets) comes from
one rule set in `domain/ConnectionQuality.kt`.

| Status | Mark | Meaning |
| --- | --- | --- |
| Up | Dot, best quality color | The latest probe on this connection answered. The median reply is under the slow limit and at most one of the recent probes failed. |
| Slow | Half dot, orange | It answers, but the median reply is at or above the slow limit (1000 ms by default), or two or more recent probes failed. |
| Down | Cross, red | Two probes in a row failed on this connection: no reply, a TLS or DNS failure, or an HTTP 5xx from the server or its proxy. |
| Unknown | Ring, grey | Checks are off, there is no result yet, the first probe failed and is being checked again, or the last result is over 30 minutes old. |
| Needs the VPN | Ring, grey | The setup uses a VPN, the service needs it, and the setup's own VPN is off (the same state as Home's VPN switch; another app's VPN does not count). The service is not probed until it is on. |

"Recent" means the latest ten probes on the same VPN state and network as the latest one, within the last
30 minutes. Probes from before the VPN turned on, or from another network, never count. Any HTTP
answer below 500, including 401 or 404, shows the server answered. Health checks keep their own acceptance
rule and read Up, Down or Unknown. A failing check while the setup's VPN is off reads Needs the VPN. A
service without a URL takes its linked check's status. An App with neither has no mark.

When probes run, while Home is visible and the screen is on:

- immediately on resume and on pull to refresh;
- every 60 seconds, for services and health checks alike;
- 10 seconds after a single failure, to confirm or clear it before calling the service down;
- 3 seconds after the VPN turns on or off;
- when a service's sheet opens and its last result is over 30 seconds old, and on Recheck.

Widgets do not probe. They show cached results, age them into Unknown after 30 minutes, and the Status
widget refreshes on tap. Limit concurrency to four and each probe to five seconds. Use HEAD, retry an
unsupported HEAD with a one-byte ranged GET, and follow at most three same-origin redirects. A redirect
outside the origin counts as an answer from the configured site. Setup and per-service switches control probing.

The service sheet shows the status with one line of explanation (reply time, the failure, or why there is
no status), then the last reply, the median, how many of the recent probes answered, the last check, when the
status last changed, route, resolved IP, HTTP code, HTTPS certificate expiry and a 50-sample sparkline.
Store at most fifty measurements per service in private memory and disk history. New and migrated
services enable probing by default. For a self-signed HTTPS endpoint, the details sheet can show
the leaf certificate’s SHA-256 fingerprint. Explicit trust binds that exact certificate to the
service and HTTPS host/port, including a same-origin redirected endpoint. Probes still check hostname and
validity. TLS policy for browsers, metadata, favicons and health checks stays under platform control.
Debug builds log probe errors with their origin and omit URL paths, credentials and query strings.

With the VPN off, the Home banner offers to turn it on when a check fails, and never reports a service outage.
Check results older than 30 minutes do not count toward a banner.

## Flame import

Input: base URL of a Flame instance. GET `<base>/api/apps` and
`<base>/api/categories` (public, unauthenticated; JSON `{ success, data: [...] }`).
Apps → services (name, url; ignore MDI icon names, use favicons). Categories →
groups, and their bookmarks → services in that group. Show a preview list with
checkboxes before importing; dedupe by URL. If the Flame instance is
unreachable, say so (likely VPN off) and offer [Turn on VPN].

## Other dashboards

**Import from a dashboard** offers a source picker. Each source is read by address, by file, or both;
every source ends in the same preview, selection and merge as Flame (dedupe by URL, groups by name).

| Source | By address (GET on the entered origin) | By file | Read |
| --- | --- | --- | --- |
| Homepage | `/api/services` (JSON; 401 when Homepage auth is on, 400 when the host is not in `HOMEPAGE_ALLOWED_HOSTS`) | `services.yaml`, `bookmarks.yaml` | groups, nested groups, `href`, entry name |
| Dashy | `/conf.yml` | `conf.yml` | `sections[].items[]` `title`/`url`, `subItems[]` |
| Homer | `/assets/config.yml` | `config.yml` | `services[].items[]` `name`/`url` |
| Heimdall | the home page HTML (no export exists) | | `section.item-container`, `a.link`, `div.title` |
| Glance | | `glance.yml` | `pages[].columns[].widgets[]`: `bookmarks` links, `monitor` sites, nested `group`/`split-column` |
| Homarr 0.x | | board JSON | `apps[]` (`behaviour.externalUrl`, else `url`), categories by `area.properties.id` |
| Bookmarks | | Netscape bookmark HTML (browsers, Linkding) | `A HREF` with the nearest `H3` folder; only HTTP and HTTPS |

Files come from Android's document picker, capped at 4 MB. YAML is read by `MiniYaml`, a small reader
for the subset these configs use (block maps and sequences, quoted and plain scalars, one-line flow
collections, block scalars, comments); anchors, aliases, tags and `!include` are read as text. Homarr 1.x
has no documented export or public API and is not supported. Glance and the files of other dashboards
are not served over HTTP, so they are file-only.

## Icons

Fetch and cache favicons on disk (`cacheDir/icons/<sha1(host)>.png`): try
`<origin>/apple-touch-icon.png`, then `<link rel=icon>` from the page HTML,
then `<origin>/favicon.ico`; resolve page-selected icons on the original scheme, host and port. Decode with `BitmapFactory` (skip SVG); max 64 KB,
4 s timeout. Fall back to a monogram (first letter on a tinted square). Do not
retry a failed fetch more than once per day.

## Privacy

Escale has no account, analytics, ads or servers of its own. The app resolves and contacts user-entered
service, icon override, health and Flame addresses. Its HTTP clients never follow server-selected
links outside the original scheme, host and port. VPN commands use local Android IPC. Opening a
service hands it to the chosen app or browser. Export and sharing use Android's document picker
or sharesheet, and only explicit export or sharing releases the configuration. Android backup and
device transfer are excluded. See [the privacy statement](../PRIVACY.md) for local system surfaces,
storage, the optional GitHub and store actions, and what those other apps receive.

## Design

Internal-tool feel, no "AI slop":
- Give each setup step one sentence. Add a short muted description under settings whose effect
  needs explaining. Keep obvious field labels on their own.
  Sentence case. No uppercase tracked eyebrows, no emoji, no pill chips
  everywhere, no gradient heroes.
- Built-in themes reserve green for the Up status mark.
  Disconnected uses red, degraded uses amber (an online connection shows nothing)
  and unknown uses grey. Graphite’s accent is cobalt `#2D5BE3`.
- Font: Geist (sans) and Geist Mono for URLs/latency/numbers, bundled in
  `res/font/` (reference
  `R.font.geist_regular`, `geist_medium`, `geist_semibold`,
  `geist_mono_regular`; keep a fallback to `FontFamily.Default` behind one
  `Typography` definition so a missing font is a one-line change).
- 4 dp spacing grid, weights 400–600, line icons (Material Symbols outlined via
  `material-icons-core` only, or simple vector drawables; do not pull
  material-icons-extended), tabular figures for numbers.
- Settings → Appearance offers Graphite (default), Paper, Ink (OLED), Slate,
  Sand, Fjord, Mono, Terminal, Dusk and Porcelain. The System choice follows
  dark/light mode using Graphite/Paper. Terminal uses Geist Mono throughout.
- One CompositionLocal supplies the active theme and its Material 3 mapping.
  Opaque sRGB tokens cover background, surface, raised surface, outline, text,
  muted text, accent, on-accent, five quality levels, unreachable, unknown and
  warning. Status marks use the very good (Up), bad (Slow), unreachable (Down) and unknown colors;
  the theme editor offers those four. Wallpaper mode makes the background and surfaces translucent.
- Customize copies the selected theme into an editable local definition.
  The editor previews Home’s service entries as color, spacing, typography,
  corners, icon treatment and layout change. Colors accept six hex digits or
  palette swatches. A warning appears below WCAG AA’s 4.5:1 minimum for text
  and muted text, warning and error labels on the three surfaces or button
  labels on the accent.
- Custom definitions have stable IDs. They can be renamed, duplicated and
  deleted. Reset to built-in reselects the source theme and keeps the custom
  copy. The selected ID and all custom definitions travel with the config.
  Schema 1 theme names migrate to built-in IDs with the previous layout,
  grouping, column count and icon treatment preserved.
- Edge-to-edge, predictive back, large-screen friendly (grid columns adapt).

## Quality

- JVM unit tests (no device needed) for: schedule next-trigger computation
  (days of week, DST change, time-zone change, overnight ranges), idle-off
  decision logic (pure function: inputs → Disarm | Rearm(at) | Prompt | TurnOff),
  banner state selection, Flame JSON mapping, config JSON round-trip and
  migration from schemas 1 through 3, setup identity, duplication, targeted imports, VPN ownership and health status parsing.
- Keep Android-free logic in pure Kotlin classes (`domain/`) so it is testable.
- Lint must pass with no errors (`./gradlew lintRelease`).
- Strings in `strings.xml` (English only for now).
- README.md: what it does, screenshots placeholder, supported VPN providers
  table, build instructions, privacy statement (no telemetry, only calls the URLs
  you configure), license GPL-3.0-or-later.
- Update `docs/development-notes.md` with anything that could not be done, any assumptions, and
  anything the maintainer must verify on a real device.

## Package layout

```
app/src/main/java/com/kyamoun/escale/
  MainActivity.kt, EscaleApp.kt (Application: simple service locator)
  domain/      pure Kotlin: model, schedule math, idle policy, banner logic, flame mapping
  data/        ConfigStore, StateStore, HealthChecker, FaviconCache, FlameImporter
  vpn/         VpnController, providers/*, VpnStateMonitor, VpnRegistry
  automation/  AlarmScheduler, AutomationReceiver, BootReceiver, NotificationHelper, VpnTileService
  ui/          theme/, home/, setup/, service/, health/, automation/, settings/, components/
```
