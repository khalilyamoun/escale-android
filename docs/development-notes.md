# Development notes

## Escale publication checks

Doorway is the default icon. All five launcher choices are device-wide and travel in the JSON appearance
settings. Replace all offers an initially off switch when the file explicitly names a different icon.
Merge, Add as new setup and older files preserve the local icon. On Android 13+ the launcher change
is atomic. Earlier versions enable the selected entry first. Startup and package replacement reconcile
the saved selection. The HOME activity and its role component are independent of those changes.

The privacy audit traced metadata, both HTTP clients used for checks, the Flame reader, DNS, VPN intents,
Custom Tabs, Android shortcuts, widgets, document providers and share grants. Redirects and HTML icon
links now stay on the original scheme, host and port. For a site that sends clients elsewhere for SSO
or icons, enter the final URL or an explicit icon override. A cross-origin redirect still demonstrates
reachability of the original site. Removing EmojiCompat's automatic initializer prevents its startup
request to a downloadable-font provider. [Network and local data flows](../PRIVACY.md)

### Verified offline

- Kotlin 2.4.21 compiled the changed application sources and the domain layer in short standalone batches against SDK 37.2 and the pinned libraries. Cached application classes supplied unchanged references. All 204 JVM tests passed together, including all 160 selection/enabled-alias combinations, legacy backup handling and same-origin redirects.
- AAPT2 compiled and linked the resources. The pinned manifest merger combined the app and 67 library manifests. The result has five launcher aliases, one enabled by default, a single HOME entry, stable share and widget targets, cloud-backup and device-transfer exclusions and no downloadable-font initializer.
- The five vector masters were checked at 16, 24 and 48 px, in monochrome and with launcher masks. Every painted foreground stays within the centered 66 dp safe circle. The archived originals match the files from the previous revision.
- A review of tracked paths, URLs, example addresses and common credential patterns found no tracked signing keys, local property files or environment files. The repository keeps its MIT license. Maven license findings and font credits are in the [third-party notices](../THIRD_PARTY_NOTICES.md).

### Before publishing

1. Done: the Gradle wrapper was regenerated from Gradle 9.9.3 with the official `distributionSha256Sum` (4f2135b7…2b1e4b) and is committed; `gradlew` keeps its executable bit.
2. Verify the GitHub repository address in `res/values/ui_strings.xml` (`source_url`) against the public destination. Enable private vulnerability reporting in GitHub settings and check the CI action pins against their labeled releases. Run `./gradlew testDebugUnitTest lintDebug assembleDebug` from a clean checkout with JDK 21 and SDK 37.2.
3. On API 26–32 and 33+, pin a widget and a service shortcut, make Escale the default HOME, and try all five icons. Check Direct Share from a browser, plain sharing, Cancel from a cold and warm task, the QS tile and notification actions. Reinstall a higher-version build over the same signed application ID, then check the selected icon, widget tap, shortcuts and default HOME again. The system launcher controls refresh timing and home-screen shortcut retention.
4. Swipe all intro slides and use Next, Skip, Start and Back. Rotate on each page, try landscape and 200% text size, and have TalkBack read the settled slide and controls. Confirm onboarding completes once. Check widget previews on an older and a current launcher and launch each installed VPN provider in the support table.
5. Export and import a nondefault icon. Try Replace all with the icon switch off and on, a legacy file, Merge and Add as new setup. Confirm Android’s backup and device-transfer paths omit private data. Test same-origin redirects, an off-site login or favicon, and an explicit external icon URL using sample services.
6. Store screenshots render from a demo setup with `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'` into `fastlane/metadata/android/en-US/images/phoneScreenshots/`. Widget sheets and the picker images for Android 8 to 11 render with `./gradlew testDebugUnitTest -Pscreenshots --tests '*WidgetScreenshots*'` into `app/build/widget-shots/`. Convert the `widget_preview_*.png` files to WebP in `app/src/main/res/drawable-nodpi/` when a widget changes. Release with `scripts/release.sh <version>` after writing the next changelog (500 characters at most). A longer `docs/releases/<version>.md`, when present, becomes the GitHub release notes. F-Droid builds from the `v<version>` tag.

Android treats a previous application ID as a separate installation. To move an existing directory
from that installation, export its JSON before removing it and import it into Escale. Widgets, the HOME
role and VPN grants are assigned by Android per installation.


### Changed files

Kotlin package directories below use `com/kyamoun/escale/`. The working notes moved from `NOTES.md` and `SPEC.md` to `docs/development-notes.md` and `docs/spec.md`. The old design files moved into `design/logo/archive/`.

| Directory | Files |
| --- | --- |
| Repository root | `.gitignore`, `AGENTS.md`, `CODE_OF_CONDUCT.md`, `CONTRIBUTING.md`, `PRIVACY.md`, `README.md`, `SECURITY.md`, `THIRD_PARTY_NOTICES.md` |
| `.github` | `PULL_REQUEST_TEMPLATE.md` |
| `.github/ISSUE_TEMPLATE` | `bug.md`, `feature.md` |
| `.github/workflows` | `ci.yml` |
| `app` | `build.gradle.kts` |
| `app/src/main` | `AndroidManifest.xml` |
| `main Kotlin` | `DashboardActivity.kt`, `EscaleApp.kt`, `MainActivity.kt` |
| `main Kotlin/automation` | `BootReceiver.kt`, `NotificationHelper.kt`, `VpnTileService.kt` |
| `main Kotlin/data` | `FaviconCache.kt`, `HttpFetch.kt`, `ServiceProber.kt` |
| `main Kotlin/domain` | `AppIcon.kt`, `ConfigCodec.kt`, `SiteRequests.kt`, `Theme.kt` |
| `main Kotlin/launcher` | `LauncherIcons.kt`, `ShareShortcuts.kt` |
| `main Kotlin/ui` | `EscaleRoot.kt` |
| `main Kotlin/ui/settings` | `AppIconPicker.kt`, `BackupActions.kt`, `BackupDocument.kt`, `ThemeEditorScreen.kt` |
| `main Kotlin/ui/setup` | `IntroSlides.kt`, `SetupScreen.kt` |
| `main Kotlin/widget` | `WidgetAppearance.kt`, `WidgetIntents.kt`, `WidgetLaunches.kt`, `WidgetVpnCommand.kt`, `WidgetVpnControls.kt` |
| `app/src/main/res/drawable` | `ic_escale.xml`, `ic_landing_foreground.xml`, `ic_launcher_foreground.xml`, `ic_mooring_foreground.xml`, `ic_notification.xml`, `ic_pixel_foreground.xml`, `ic_waypoint_foreground.xml`, `widget_preview_mark.xml`, `widget_preview_service.xml`, `widget_preview_services.xml`, `widget_preview_status.xml`, `widget_preview_timers.xml`, `widget_preview_vpn.xml` |
| `app/src/main/res/layout` | `widget_status.xml`, `widget_timers.xml`, `widget_vpn_compact.xml` |
| `app/src/main/res/mipmap-anydpi-v26` | `ic_launcher.xml`, `ic_launcher_landing.xml`, `ic_launcher_mooring.xml`, `ic_launcher_pixel.xml`, `ic_launcher_round.xml`, `ic_launcher_waypoint.xml` |
| `app/src/main/res/mipmap-anydpi-v33` | `ic_launcher.xml`, `ic_launcher_landing.xml`, `ic_launcher_mooring.xml`, `ic_launcher_pixel.xml`, `ic_launcher_round.xml`, `ic_launcher_waypoint.xml` |
| `app/src/main/res/values` | `app_icon_strings.xml`, `backup_usage_strings.xml`, `colors.xml`, `intro_strings.xml`, `mark.xml` |
| `app/src/main/res/xml` | `data_extraction_rules.xml` |
| `test Kotlin/data` | `ProbeRedirectTest.kt` |
| `test Kotlin/domain` | `AppIconTest.kt`, `ProbeCertificateTest.kt`, `SharedLinkTest.kt`, `SiteRequestsTest.kt` |
| `design/logo` | `README.md`, `doorway.svg`, `landing.svg`, `mooring.svg`, `pixel.svg`, `waypoint.svg` |
| `design/logo/archive` | `README.md`, `concept-a.svg`, `concept-b.svg`, `concept-c.svg`, `concepts.png` |
| `docs` | `development-notes.md`, `spec.md`, `vpn-providers.md` |
| `docs/fdroid` | `README.md`, `com.kyamoun.escale.yml` |
| `fastlane/metadata/android/en-US` | `full_description.txt`, `short_description.txt`, `title.txt` |
| `fastlane/metadata/android/en-US/changelogs` | `13.txt` |
| `third_party/apache-2.0` | `LICENSE.txt` |

The ignore-rule change also exposes the existing `gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar`. The Gradle 9.9.3 properties file and MIT license were already present.

## Home screen widgets

VPN switch, Services, Status, Single service and VPN timers each keep a launcher-specific
binding. A widget can follow Work while Home displays another setup. Services can show one
group or a hand-picked list. Tapping a service opens its setup through the dashboard, including
app lock and the normal VPN, missing-app and work-profile flows.

The VPN switch and timer buttons recheck the setup, provider, ownership and live network
at dispatch. A second tap while a change is in flight cannot reverse the first. Direct
commands persist their verification deadline. A guided action opens an activity and can
continue an existing handoff. Status reads per-setup measurements from private storage.
Only its refresh tap requests new probes and health checks from the widget, at most once
per setup per minute. All five support a 30-minute launcher redraw and live updates.

The changed Kotlin sources compiled in short batches with Kotlin 2.4.21 and the cached
project dependencies. AAPT2 linked the manifest, layouts and previews against SDK 37.2.
All 196 JVM tests passed. Launcher rendering and provider handoffs still need a device.

### Widget files

Kotlin paths below start at `com/kyamoun/escale/`.

| Directory | Files |
| --- | --- |
| `widget/` | `WidgetProviders.kt`, `WidgetUpdates.kt`, `WidgetViews.kt`, `WidgetAppearance.kt`, `WidgetSummaries.kt`, `WidgetCollectionService.kt` |
| `widget/` | `WidgetConfigureActivity.kt`, `WidgetForm.kt`, `WidgetChooser.kt`, `WidgetStore.kt`, `WidgetPin.kt` |
| `widget/` | `WidgetIntents.kt`, `WidgetLaunches.kt`, `WidgetRefresh.kt` |
| `widget/` | `WidgetVpnCommand.kt`, `WidgetVpnControls.kt`, `WidgetVpnDispatch.kt`, `WidgetVpnReceiver.kt` |
| App and UI | `EscaleApp.kt`, `MainActivity.kt`, `ui/EscaleRoot.kt`, `ui/automation/ForegroundVpnRequests.kt`, `ui/setup/SetupScreen.kt`, `app/src/main/AndroidManifest.xml` |
| `automation/` | `AlarmScheduler.kt`, `AutomationEngine.kt`, `BootReceiver.kt`, `VpnCommands.kt` |
| `data/` | `FaviconCache.kt`, `HealthChecker.kt`, `ProbeHistory.kt`, `SetupTimerDeadlines.kt`, `StateStore.kt` |
| `domain/` | `AppLock.kt`, `Contrast.kt`, `Models.kt`, `WidgetBinding.kt`, `WidgetRefresh.kt`, `WidgetStatus.kt`, `WidgetVpnPolicy.kt` |
| `res/layout/` | `widget_message.xml`, `widget_preview_services.xml`, `widget_row.xml`, `widget_service.xml`, `widget_service_compact.xml`, `widget_services.xml`, `widget_status.xml`, `widget_timers.xml`, `widget_vpn.xml`, `widget_vpn_compact.xml` |
| `res/drawable/` | `widget_cross.xml`, `widget_dot.xml`, `widget_key.xml`, `widget_ring.xml`, `widget_surface.xml`, and `widget_preview_{service,services,status,timers,vpn}.xml` |
| `res/xml/` | `widget_{service,services,status,timers,vpn}_info.xml` |
| `res/values/` | `widget_config_strings.xml`, `widget_navigation.xml`, `widget_style.xml`, `widget_views.xml`, `widget_vpn.xml`, plus `res/values-v31/widget_dimensions.xml` |
| Tests | `data/AutomationSessionTest.kt`, `data/SetupTimerDeadlinesTest.kt`, `domain/WidgetBindingTest.kt`, `domain/WidgetRefreshTest.kt`, `domain/WidgetStatusTest.kt`, `domain/WidgetVpnPolicyTest.kt` |
| Documentation | `docs/spec.md`, `docs/development-notes.md` |

### Widget device checks

- On API 26–30, add all five from the widget picker, inspect preview images and cancel
  configuration. On API 31+, inspect layout previews, long-press to reconfigure, and resize
  the 1 × 1 widgets. Try pinning from Settings and onboarding with supported and unsupported launchers.
- Use two setups and two widget instances. Test Tailscale, a named WireGuard tunnel,
  a guided provider and denied tunnel permission. Tap twice, switch VPN apps mid-command
  and try turning off Work from Home’s widget. Check the owner name and the actual VPN
  state on a timeout. Repeat with two setups sharing a provider and with an external VPN.
- Change the VPN from its app, Escale, the tile, a schedule and a timer. Watch all
  instances, including a non-active setup. Kill the Escale process mid-verification,
  then check recovery after the alarm, a reboot and a package update. Test deferred
  alarms in Doze with exact-alarm permission disabled.
- Open Link and App services from a collection and a single widget. Test connect-before-open,
  a missing app, a paused work profile, authentication cancellation and rotation while unlocking.
  Enable name hiding and check cached rows, icons, initials and TalkBack descriptions.
- Rename and delete bound setups, groups and services. Check that renames appear and the
  removed state opens the picker. Refresh an inactive setup’s Status twice, switch offline
  and check the last measurement time. Compare timer deadlines with the setup’s automation
  screen across midnight and a time-zone change.
- Check system light/dark changes, custom theme contrast, large text, long setup names,
  rounded corners and scrolling on a small launcher grid.

## VPN settings review

Home’s menu, Settings and a long press on the Quick Settings tile all open **VPN & automation** for
the active setup. With several setups, the title also names the one being edited. Onboarding and Add setup reuse its connection fields. Each setup still owns its
VPN, opening rules, timers and schedules.

| Before and where it appeared | After | What it does and why it changed |
| --- | --- | --- |
| VPN required + Provider during onboarding and on the VPN page, a separate VPN picker in Add setup | Connection → VPN app, including No VPN | One choice enables the setup’s VPN controls and selects the app. No VPN disables them. |
| Tunnel, profile and custom package in two different forms | Connection → Tunnel name, Profile name or App to open | One set of fields selects the WireGuard tunnel, OpenVPN profile, other installed app or Android VPN settings. Only the selected app’s fields appear. |
| Connect before opening beside the provider, Needs VPN in the editor and details | When opening services → Turn on before opening web services, with Needs VPN stays per service | The setup switch applies to marked web services. A marked Android app already requests the VPN. The editor explains the difference. Details show Needs VPN beside the live VPN status. |
| Suggest VPN under automation, and Open and Turn on VPN and open could do the same thing in service details | When opening services → Suggest turning on VPN | Home waits for a failed check or failed service open. Failed web-service and Flame actions respect the switch. Details offer both opening actions only when they have different effects. |
| Idle-off enabled/presets/custom and Count device traffic, in onboarding and automation | Turn off automatically → When idle and Count phone traffic as activity | Off disables idle. Otherwise the delay measures inactivity in this setup. Optionally, at least 200 KiB/min across all phone apps also counts as activity. |
| Turn off after leaving Escale with its own mode | Turn off automatically → After leaving the app | Counts time away from this setup, including switching setups. Returning cancels the countdown. |
| Hard/Safe in both idle and leave | Turn off automatically → Ask before turning off | One switch makes both triggers wait for confirmation. Explicit schedules and fixed timers keep their deadlines. |
| On/Off schedule rows with the overnight example only in onboarding | Schedules → Turn on / Turn off | Pick days and a local time. The same list and example appear during onboarding and later. |
| Test connection, Connect, Disconnect, and differently worded Home actions | Turn on / Turn off | These are manual actions on the selected setup’s connection. Provider-specific guidance still names the controls in the provider’s app. |
| On for 30 min, bare durations, and notification shortcuts | Keep on for 30 min / 1 h / 2 h | Home, the VPN page and the status notification share fixed timer choices. The tile starts the 30-minute timer when off and turns the VPN off when on. The event log names the action and its setup. |
| Keep 30 min in the idle question and Keep on in the leave question | Ask again in 30 min and Keep on | The first postpones an idle question and protects against leaving during that interval. The second ends this departure’s timer. A fixed timer requests turn-off at expiry. |
| Notification and exact-alarm prompts near timer controls, and WireGuard permission among provider settings | Android permissions and WireGuard tunnel control under Connection | Notifications deliver questions and guided actions. Exact alarms improve timing. Tunnel control grants access to the named WireGuard tunnel. Starting a quick timer no longer opens a second permission dialog. |

Schema 4 writes one `automation.askBeforeTurningOff` value per setup. On upgrade or import from
schemas 1–3 it becomes true when either **enabled** trigger used Safe. Missing legacy modes mean
Safe for idle and Hard for leave. Disabled triggers do not contribute. Thus if the two enabled
triggers disagreed, both now ask. A fresh setup defaults to off. Replace all restores the flag.
Merge keeps the local value in a matched setup and takes the incoming value in a new setup.

The standalone Kotlin 2.4.21 compiler checked the changed sources against the cached release
dependencies and SDK 37.2. AAPT2 linked the resources. All 176 repository JVM tests passed,
including migration, saved notification replies, provider retries and service opening. APK
packaging, release shrinking and lint remain for the maintainer.

### Device checks

- Open VPN & automation from Settings, Home and the tile. Check Back returns to the expected
  screen. Select No VPN and each VPN app in onboarding, Add setup and Settings. Verify WireGuard
  tunnel permission, OpenVPN profiles and another installed VPN app on a phone.
- Set different delays for leaving and idle. Leave, return, switch setups and generate phone
  traffic. Check both settings of Ask before turning off, including stale notification replies
  after changing it. Repeat with notifications denied, exact alarms denied and Doze.
- Compare the 30-minute timer from Home, settings, the status notification and the tile. Compare
  expiry with Ask again in 30 min and Keep on. Check setup names, action verbs and times in the log.
- Try marked and unmarked web and app services with the VPN on and off. Check a pending probe,
  a failed check, Flame failure and a service long press with suggestions enabled and disabled.

## Share a service

A text share opens the Web service editor with Name focused. Android 10 and later can suggest
“Add to ‹setup›” directly. API 26–28 use the ordinary Escale target. Setup visits determine
shortcut order and stay local to the device. Android and the launcher control placement.

Bare LAN addresses use the app’s existing HTTPS default, including IP addresses with ports.
The shared title or a short preceding label takes priority over page metadata. Users can correct
invalid text in place. Duplicate checks use the same normalized Web URLs as backup merge and run
again inside the save transaction. Saving a share in another setup selects that setup and shows
the saved row. Cancel preserves an existing dashboard task.

All 168 repository JVM tests passed with the standalone JUnit runner. The changed Kotlin and
Compose sources compiled against the pinned release dependencies and SDK 37.2. AAPT2 linked the
manifest and resources. Full APK packaging, release lint and the Android checks below remain unverified.

### Sharing device checks

- Share from a browser and a text selection on API 26–28 and API 29+. On a recent device, visit
  five setups, then add, rename and delete one. Check shortcut labels and destinations, plain-target
  fallback and launcher cache updates.
- Share a URL with a subject, multiline text, a bare LAN address, an unsupported scheme and a very
  long URL. Check the focused Name field and keyboard. Type before a slow page-title response arrives.
- Share into a cold and a running dashboard, including when Escale holds the Home role. Cancel
  by button and by Back. Check the sender resumes and an existing dashboard keeps its position.
- Share while locked and during first-run onboarding. Rotate on the prompt and in the form,
  background the task, kill its process, then resume it. Check the selected setup and typed name,
  that authentication runs once per lock event, and that a completed share does not reappear.
- Try all three duplicate actions, including the same address in two setups. Check Open with
  connect-before-open enabled. Save to an offscreen group in grid, list and compact layouts.
  Check scroll, highlight, large text, landscape and TalkBack.

## Multiple setups

A setup groups a directory and its VPN for one machine or purpose. Home’s title switches setups,
even on a new install with only Home. Appearance stays device-wide. The setup name is always visible
and does not depend on color. App pins, privacy controls, launcher settings and app lock are shared.
Each setup keeps its dock order, service exclusions, opens, suggestions and probe measurements.
Hiding a launcher app from suggestions applies across setups. Clear usage history clears all setups.

On upgrade, schemas 1 and 2 are rewritten atomically as Home with their original settings and IDs. Legacy private histories and
schedule calendars use the same Home ID. Each fresh install gives its first setup a unique ID.
Copies and Add as new setup remap item references and start with empty histories. Merge matches
ID first, then name. Replace all retains its app-lock authentication check. The import reader
still caps input at 1 MiB. External app activity starts a new collection interval when switching
setups. Usage, measurements and VPN sessions stay local.

Every setup’s schedule stays armed. A connection or pending request belonging to another setup
takes precedence over a new Connect. Disconnect or finish the owner’s request before requesting
a handover. A background action also skips an unidentified VPN. Only the owning setup can end
a matching session. Two Tailscale setups use the same Tailscale app and tailnet selection.

The pinned Kotlin 2.4.21 compiler checked the changed application sources in bounded batches
against the cached release classpath and SDK 37.2. AAPT2 compiled and linked the resources.
All 151 JVM tests passed across 29 test classes. Gradle packaging, R8, release lint and Android
runtime verification remain for the maintainer.

### Setup device checks

- Upgrade a configured v2 install with a mixed dock, app lock, work-profile service, scheduled VPN
  and recorded opens. Check Home’s IDs, order and history, then export and inspect the current schema.
- Name the first setup, skip the optional onboarding steps and reopen Home. Add a second machine,
  duplicate it, rename it, reorder it and confirm a named deletion. Try the one- and ten-setup limits.
  Check the switcher on a small screen, with large text and with TalkBack.
- Switch during a slow probe, Home search, a service edit in the other dashboard task and a pending
  VPN-before-open. Use two setups with the same imported service ID. Check search, probe results,
  usage counts and suggestions. Share a URL into the other setup with a group and linked check.
- Run Tailscale alongside a setup for a named WireGuard tunnel, then try two setups using Tailscale.
  Start the owner’s quick or leave timer, select the other setup and let its OFF schedule fire.
  Check the owning session, log names and notification actions. Repeat with simultaneous ON schedules,
  an external VPN, reconnect, process death, reboot, Doze and inexact-alarm delivery.
- Try the Quick Settings tile before and after switching. Lock the dashboard, trigger the tile,
  rotate, then unlock. Verify its original setup receives exactly one command. Check API 26 and
  an API 34+ device for tile text, permissions and launches.
- Preview and restore a combined export. Try Replace all with biometric cancellation, Merge twice
  with colliding item IDs and a different setup order, and Add as new from a v2 file. Check that
  themes and launcher pins are shared while histories, thresholds and service pin positions stay separate.

## Turn off after leaving Escale

The leave timer defaults to Off. Schema 2 backups include its original delay and mode.
Replace all restores them, and Merge keeps the local timer preferences.

The alarm belongs to a departure and the VPN network active at that time. A connection
already requested from Escale can acquire its network handle after the activity stops.
A cold receiver checks live VPN capabilities before acting. A reboot or a different VPN
network retires the previous departure. When Android hides the VPN owner, Escale needs
a previously verified connection to identify a specific provider. Named tunnels also
need verification. The “any VPN” choice accepts any active VPN transport.

With confirmation enabled, Escale asks once per departure. Keep on ends the leave cycle.
Ask again in 30 min on the idle notification protects the connection for that interval.
Closing a task after its timer starts leaves the alarm armed. A reporting Custom Tab
keeps the visit open through a live browser session. If Android kills Escale while
that tab is visible, the browser loses the callback connection and a later hide cannot
start a timer in the dead process.

Standalone Kotlin 2.4.21 compiled the changed sources against the cached release
dependencies and Android SDK 37.2. AAPT2 linked the resources and manifest. All 130
repository JVM tests passed. Packaging, release lint and the Android checks below
remain for the maintainer.

### Leave timer device checks

- Try Immediately, 30 s, 1, 5 and 10 minutes with Home, Back, a Recents swipe and screen-off. Return just
  before expiry with app lock enabled. Rotate, change theme and switch system dark mode
  with one or both dashboard tasks visible.
- Open a service in a reporting Custom Tab. Wait past the delay, cover the tab, return
  through Recents, then close it. Repeat with a browser without callbacks, a native App
  service and an app launched from Escale as the default home app.
- Kill the background process after leaving and verify delivery and notification actions
  on a cold start. Repeat under Doze with exact alarms denied, change the wall clock,
  and reboot during the countdown. Check the inexact-alarm hint and the event time.
- Try a verified direct provider, a guided provider, a different VPN and a named tunnel.
  Disconnect and reconnect externally before expiry. Try idle-off first and leave-off
  first, an active scheduled ON session, a quick timer and an idle notification snooze.
- With Ask before turning off enabled, try Turn off, Keep on, dismissal, notifications denied and returning
  before answering. Open and leave again to start another cycle. Confirm one leave
  prompt per departure and a reason such as “Left Escale 5 min ago” in the log.

## App services

Schema 2 accepts the new fields. A service without a kind remains a Link, including
its existing native-app override and browser fallback. App services accept an omitted,
null or empty reachability URL. Personal entries use a null user serial. Work entries
save the Android profile serial, which is local to the device. Multiple launcher
activities for the same package and profile produce a single picker entry.

With a provider configured, Needs VPN opts an App into connect-before-open even when
the global link preference is off. A failed or timed-out connection opens the app
with a short notice. Cancel on the waiting banner abandons the launch. With VPN
features disabled, ordinary App opens go directly to the selected profile.

Kotlin 2.4.21 compiled the changed sources in short offline batches against SDK 37.2
and the cached release dependencies. AAPT2 compiled and linked the resources. All 112
repository JVM tests passed. Gradle packaging, release shrinking and lint remain
unverified for this change.

### App service device checks

- Install the same app in personal and work profiles. Add each from **+ → App** and
  from the unlocked drawer. Check launcher badges, names, App info and launch destinations
  in the directory, search, suggestions and dock. Try a package with several launcher
  activities and a package with only Android's generated App info shortcut.
- In grid, list and compact layouts, compare an app with no endpoint, one with only
  a linked check, and one with a server URL. Expect no indicator, check status, and
  probe status respectively. Change kinds in both directions, reorder, pin, export,
  and merge twice. Check that old links with a native override still open as before.
- Try a verified tunnel, a different active VPN, direct-provider failure, guided
  confirmation, timeout, explicit Connect and open, and Cancel. Rotate or lock the
  phone during the provider trip. Confirm one service open in usage history and an
  updated idle-off deadline after launch. From locked Home, check that the public
  drawer keeps service creation behind the lock.
- Disable, uninstall and reinstall an app with the dashboard visible. Check **Install**
  with and without a marketplace handler. Pause a work profile with and without a
  personal copy installed. Test Android's unpause prompt on API 28+ and the settings
  hint on API 26–27 or on a policy denial. On API 35+ Escale tries the work-profile
  marketplace first. For older releases or a removed profile, Android routes the
  marketplace or Play web URL. Verify the installation profile on the device.

## Correctness

- Startup loads configuration and runtime state on an I/O dispatcher. The activity, tile and receivers use the same initialized services. Foreground activity tracking survives removal of the dashboard during app lock. Health polling follows the activity lifecycle and runs at 30-second intervals only on Home.
- VPN state comes from default-route capabilities and a callback for VPN transports. Control requests retain pending verification across process death and support Tailscale’s single legacy retry. Android can hide the VPN owner UID. When a pre-existing VPN makes attribution ambiguous, Escale asks the user to confirm the selected provider or tunnel before opening the service.
- Calendar alarms keep the due occurrence through inexact delivery. If several events became due, the newest determines the action, with OFF winning ties. A spring gap advances by the gap and an autumn overlap uses the earlier offset once. Time and zone changes recalculate the calendar. Relative timers use elapsed-realtime alarms and persisted deadlines.
- Confirmation prompts replace the previous notification and recheck the prompt and policy before accepting an action. Disabled notifications are logged. A fixed timer takes priority over idle-off. Direct background requests use callbacks and a verification alarm so a receiver can return while the provider responds.
- Services, groups, providers and schedules update the latest config. Title suggestions respect manual edits. Edited checks get fresh results. Flame imports scope group identities to the source and deduplicate URLs. SAF import reads the JSON stream off the main thread, migrates its document version and validates references before presenting it. Favicon caches distinguish source URLs sharing a host.
- The tile, alarm and notification actions use immutable pending intents. A separate explicit network callback lets Android wake the private receiver while idle-off is enabled or a quick timer awaits connection. Its pending intent is mutable so Android can supply the network handle, which the receiver checks against current capabilities. External entry points are the dashboard activity, the optional HOME alias and the permission-protected tile service. Package visibility includes launchable apps, known providers and VPN services.

## App lock

Schema 2 migrates version 1. Missing security settings decode to disabled with an immediate timeout. Enrollment requires successful local authentication. Merge retains local security settings. Replace all imports the lock preferences and authenticates before enabling a lock on an unlocked configuration. Process death requires fresh authentication. Rotation retains the current session, and the background grace period uses a monotonic clock.

The activity applies `FLAG_SECURE` before loading the dashboard and keeps it while app lock is enabled. This protects any frame Android might capture for Recents, including the last unlocked frame. Screenshots are blocked while the dashboard is open. Share and tile navigation wait behind the same gate. Notification actions operate independently.

Biometric is the sole new direct dependency. A Gradle constraint keeps its transitive Fragment at 1.3.6 or later. The installed Activity 1.12.4 lint rule requires Fragment 1.3+ for permission and document launchers because earlier FragmentActivity versions mishandle their request codes.

Android 11 and later use strong biometrics or the device credential. The Android 8–10 path uses Biometric 1.1.0’s non-crypto weak biometric default and its legacy credential fallback. A credential must be configured to enable the lock. If it is removed after enrollment, set a device credential again to unlock Escale.

Rotate during a backup restore that would enable the lock. The system prompt survives rotation. If rotation replaced the import preview, Escale asks you to choose Replace all again so the approval applies to the current preview.

## Unslop pass

| Screen | Changes |
| --- | --- |
| Setup | Each step opens with one sentence. The automation step shows a sample overnight schedule. The first step uses the launcher mark and a provider test. The appearance preview uses Home’s service rows. |
| Home | Names, endpoints and group totals align on ruled rows. Geist Mono carries hosts and counts. A single provider control changes with VPN state, with the timer next to it. Pull to refresh and the overflow menu share the same refresh action. |
| Add or edit service | URL and name lead, with an icon preview. A new-group field appears on selection. Manual names survive late metadata responses. |
| Health | Status, endpoint, latency and change time use consistent positions. Short labels and restrained status colors keep failed checks easy to find. |
| VPN and automation | Provider tests, timers and schedules have distinct controls. Weekdays follow the active locale. Log entries show trigger, result, time and latency. |
| Settings and Flame | Settings that need explanation have up to two lines of muted text below the label. Field/value rows keep the control and its description together. Backup actions share one column. Flame uses a selectable service list. |
| Lock | A focused lock screen presents the system prompt once. Its mark and manual Unlock button remain after dismissal. The public launcher offers Services, Apps and phone access. |

Graphite retains the original cobalt accent. The screen work follows *Unslop* by Damir Sokolovsky (CC BY 4.0).

## Theme engine

Ten built-in themes provide complete palettes and display defaults. The Android System choice resolves to Graphite or Paper. Version 1 migration preserves the selected palette, grouping, layout, column count and icon treatment. Older releases rendered a fixed accent, so migration uses the matching built-in’s accent.

The editor previews the service entries used on Home. Controls for an editable theme use Graphite or Paper so a low-contrast trial remains reversible. AA checks use opaque sRGB values for primary, muted, warning and error text on the background and both surfaces, plus the text on the accent. Wallpaper contrast also depends on the image behind the activity.

On a device, try the ten themes with small and large text. Check Terminal’s type, the four icon treatments with opaque and transparent favicons, the System choice across a dark-mode change, the live preview while entering hex colors and the low-contrast warning. Rotate with a color field focused. Export several renamed custom themes, restore them and confirm the selected theme, corners and layout survive.

## Icon

The five Escale marks share an adaptive safe area and a single-color silhouette. [Current designs and rationale](../design/logo/README.md)

## Storage and measurements

- The previous committed pass built on the maintainer machine with 45 passing JVM tests, release R8 and zero lint errors. The current pass retains the pinned toolchain and adds no dependencies.
- Merge preserves current single-value settings and order. A colliding group/check/service ID receives a fresh ID and its imported references follow. Checks beyond the ten-check limit are skipped and affected imported services have no linked check. Backup does not transfer launcher role, usage access or biometric enrollment. Profile serials refer to the originating device, so a restored pin can be unavailable on another device.
- The event and probe journals live in Android’s private no-backup directory. Clearing usage history also advances the external-event cursor, so previous events stay cleared.
- The probe route uses Android’s default network for this UID. Split-tunnel policy can route individual destinations differently. The resolved address is a DNS answer for the probed hostname. Android’s HTTP API does not expose the selected peer address. Android usage events also do not provide past route context. Escale leaves those event fields unknown.
- The quality thresholds deliberately use an OR for the Bad tier. A slow endpoint with little packet loss can stay Bad. A failed latest probe immediately takes priority. An HTTP 503 can be reachable while its linked health check is down.

## Offline checks for the theme and launcher pass

The standalone Kotlin 2.4.21 compiler and JUnit 4.13.2 ran all 66 domain tests. These include
schema migration, a full-field backup round trip, repeated merges, theme contrast, search and
launcher navigation, profile-specific pin identities, reorder bounds, suggestion ranking and
the quality thresholds. AAPT2 compiled and linked the resources against Android 37.2. The whole
application compiled against AAPT2-generated resource IDs and all 58 artifacts on the cached
release classpath. Seven in-memory HTTP exchanges covered success, error codes, HEAD rejection
or an early close, ranged GET and redirect limits. Standalone AGP 9.5.3 lint with the cached
release model and its AndroidX rules reported **0 errors and 12 warnings**. These cover OS-version
resources, backup declaration, resource usage and KTX suggestions. The monochrome icon layers are
in the API 33 adaptive-icon resources. Gradle and release shrinking await the maintainer build.

## Verification on devices

- Build with SDK 37.2, run the unit tests and release lint, then check the signed and unsigned R8 builds and measure the release APK.
- Test API 26–29 with fingerprint plus PIN and with a credential alone. Test API 30+ with strong biometrics, a credential, cancellation, biometric lockout and a device without a secure lock. Rotate during authentication. Test all four delays, cold starts, process death, screen-off, Recents, shared URLs, SAF return and tile long-press while locked.
- Exercise Tailscale primary and legacy actions, WireGuard permission and remote control, and both OpenVPN apps. Check an external VPN, split tunnels, always-on policy, rapid conflicting commands, and provider launches from the tile on both sides of API 34.
- Verify immediate and confirmed idle turn-off, Ask again in 30 min, unanswered and stale prompts, traffic counter resets, fixed timers and the 22:00–14:00 scheduled session. Repeat under Doze, notification denial, exact-alarm denial, reboot, process death, time changes and timezone changes.
- Verify Android 17 LAN permission, local-only Wi-Fi, Share, SAF, Flame selections, icon overrides, Home-only polling and drag ordering. Check small screens, large text, tablets, alternate themes, TalkBack and adaptive/themed launcher masks.


## Follow-up device checks

- Enable and decline the home role on API 26–28 and API 29+. Reopen settings to verify the actual default. Test the normal task in Recents and the HOME task outside Recents. Press Home over a drawer, nested dialog, service sheet and edit mode. Verify that Back at the launcher root stays home.
- From a locked launcher, try Apps, dialer and emergency dialer without completing a call. Test credential fallback after biometric lockout, cancellation, removal of device credentials and work-profile pauses. Test screen rotation, fold/unfold, multi-window, process death and font scaling with the drawer and editor open.
- On a disposable debug install, corrupt the private config and cold-start the HOME alias. Verify the empty directory, usable drawer and archived original file.
- Verify badged work apps, live installs/removals, cross-profile launch/app-info policies, system uninstall confirmation, transient system bars and wallpaper on a real launcher. Compare restored dock entries on a second device with different profile serials.
- Open services from Home and suggestions and apps from the drawer, search and dock. Verify MRU cold start, above-dock exclusions, a block, usage-access denial/revocation and clear history. Export and inspect the JSON for preferences and the absence of events/probes. Try SAF and Share import, local lock enrollment, malformed backups, duplicate URLs/IDs and colliding theme names.
- Drag across group headers in grid, list and compact layouts, including an empty group. Let a health refresh finish during a drag. Try edge scrolling, orientation change, Undo and TalkBack move actions. Try a tap, a short swipe, a still long press and a hold followed by movement on the same tile. Repeat on the mixed service/app dock, checks and schedules. Reopen the process and verify order. Import an older app-only dock, pin a service between two profile apps, then export and restore it.
- Probe a 200, 401, 503, HEAD-405, redirect chain, TLS failure, DNS failure and timeout. Test a first failure, a successful recovery, expired/soon-expiring certificates and optional LAN permission. Compare the fingerprint of a private certificate before pinning, rotate the certificate, then verify the pin rejects the replacement. Test a hostname mismatch and redirects across ports. Watch the debug event log for probe failures. Cross-check threshold edits, VPN changes and the work performed while locked, screen-off or outside Home.

## Extra features

| Addition | Why it fits |
| --- | --- |
| Home service search | Finds a service by name, hostname or group when its tile is off-screen. |
| Keyboard shortcuts | Ctrl+K, Ctrl+N and Ctrl+R keep search, creation and refresh accessible from a tablet keyboard. Enter opens the first search match. |
| Turn on before opening web services | An optional VPN setting waits for Android to observe the connection before opening a marked web service. A pending open can be cancelled. |
| Service notes | Keeps a rack location or maintenance hint with its service. Notes travel in the regular JSON backup, so credentials belong in a password manager. |
| Share status | Sends a brief network, VPN and check-count summary through the system chooser without including endpoints or notes. |
| Duplicate service | Starts a draft from an existing entry. A new ID and an empty certificate pin let the copy acquire its own trust and history. |

## Phone feedback checks

- Cold-start the locked dashboard, cover it with the notification shade, then return focus. Expect one prompt. Try Back, the negative button, manual Unlock, temporary and permanent lockout, and rotation in both the biometric and credential prompts. Repeat after screen-off across each timeout. Home, Apps, dialer and emergency access should stay usable from the public launcher.
- Add a LAN HTTP service with no health check. Compare its first successful probe, first failed probe and subsequent recovery. For a private HTTPS endpoint verify the certificate fingerprint independently, confirm it, then test renewal and a hostname mismatch. On Android 17+, exercise both local-network permission outcomes.
- Hold, release and drag in grid, list and compact views with grouping on and off. Drop into an empty group, across adjacent headers and at the end of the list. Finish a drag during probe refresh, rotate mid-drag, then compare the saved order after reopening. Repeat with the Move menu and TalkBack.
- Exercise the service sheet with large text, long URLs, a disabled probe and a linked failing check. Confirm pinning, removal and Undo retain the service’s position and dock pin. Try the real provider’s permission and guided connection screens before an open, and cancel an open before the VPN connects.
- Compare drawer details for personal and work-profile apps. Size covers the readable base and split APK files. Android can withhold another profile’s update date or APK metadata. Check locked drawer privacy, search from a hardware keyboard and the text passed to the status sharesheet.

For VPN-before-open, rotate during WireGuard’s tunnel-permission dialog and during a provider
response. Try a guided provider with notifications denied, then return to the unlocked dashboard.
One connection request and one service launch should be enough.

## Phone feedback verification

AAPT2 linked the application resources for SDK 37.2. The standalone Kotlin 2.4.21 compiler
compiled the application against all 58 resolved release artifacts. All 82 JVM tests passed,
including lock gating, quality after the first failure, certificate pin scope, mixed dock
backup and undo, search, open counts and VPN-before-open selection. Ten in-memory HTTP/HTTPS
cases covered redirects, HEAD fallback, error responses and TLS pin isolation. These checks
ran offline. The maintainer’s Gradle/R8 build and the device checks above cover packaging
and Android runtime behavior.

Standalone release lint with the AndroidX rules reported **0 errors and 15 warnings**. Two
warnings flag the requested LAN cleartext policy and the probe-only X.509 trust manager.
The pin tests check rejection during fingerprint inspection, exact certificate and origin
matching, and replacement detection. Device checks still cover Android’s hostname verifier.

## Review fixes and device checks

Standalone Kotlin 2.4.21 compiled the final application against the 58 cached release artifacts and SDK 37.2. AAPT2 linked the resources and manifest, and all 101 JVM tests passed. Gradle packaging, R8 and lint remain for the maintainer.

- SAF imports accept up to 1 MiB of UTF-8 JSON. If the private configuration cannot be read or an invalid file cannot be archived, Retry reloads the original. Public launcher actions stay available during recovery. On a low-storage test device, verify failed automation writes show the storage message and the drawer still launches apps.
- Start a VPN-based ad blocker, then try the Tailscale Turn on action and a VPN-only service. Verify the installed receiver's primary and alternate actions. With idle-off disabled, start a guided quick timer, leave for the provider and kill the Escale process. Check the network wakeup and original hard-off deadline during inexact alarm delivery.
- With the device unlocked and Escale locked, tap the tile, cancel, rotate and unlock. Confirm the original action executes once. Repeat with an expired background grace period and on both sides of API 34. From the launcher's manual Unlock page, Back should return to public Home.
- Edit notes in one task while moving or deleting the service in the other. Try a second finger during a cross-group drag and edge scroll. Check that a same-origin redirect to an unreachable endpoint reports the destination error and that disabling every probe leaves the history file's timestamp stable.

## Unslop verification

Checked in Compose source. Each box covers the named screen or state. Visual and interaction checks that require Android are listed below.

### Entry and setup

- [x] Startup and configuration recovery. The mark, Retry and public Home actions share a scrollable surface that fits short windows.
- [x] Lock and public Home. Manual Unlock, authentication errors, Apps, phone and emergency actions can wrap and scroll.
- [x] Setup 1 of 4, VPN access. The step description sits under the heading with the provider, test and permission controls.
- [x] Setup 2 of 4, services. Add and import share one action list, followed by layout choices and one labeled Home preview.
- [x] Setup 3 of 4, health checks. The short introduction scrolls with the optional checks and count.
- [x] Setup 4 of 4, automation. The description, overnight example and no-provider state use the same form spacing. Back, Skip and Finish share a wrapping footer.

### Dashboard and launcher

- [x] Home grid, grouped and ungrouped. Columns fit the available width and font size, names have two lines, and hosts keep both ends visible.
- [x] Home list, grouped and ungrouped. Service names, hosts, app availability and quality marks align, with rules only between entries.
- [x] Compact Home, grouped and ungrouped. Rows keep a 48 dp minimum and grow for names and unavailable-app labels.
- [x] Empty Home, empty groups and edit mode. The directory has a shared empty state. Group targets, move menus, destinations and Undo remain available.
- [x] Home toolbar, status, banners, timer and overflow. Labeled icons and a second toolbar row make room at large text sizes. The VPN panel scrolls with the directory in short windows.
- [x] Service search. Search, empty directory, no matches and results have distinct states, with separate 48 dp open and details targets.
- [x] App drawer, locked and unlocked. Loading, empty inventory and no matches have separate messages. Profiles, package search and the keyboard action share a width-limited layout.
- [x] Dock. App and service shortcuts use scalable labels, with an unavailable-pin fallback, reorder actions and a distinct uninstall action.
- [x] Suggestions. Both placements share the dock’s shortcut treatment. An empty row takes no space and the exclusion menu scrolls.
- [x] Drawer app details. Loading, unavailable metadata, public metadata and unlocked usage/pin controls use one adaptive key/value grid.
- [x] Keyboard shortcuts, share status, pending VPN open and storage error. The toolbar keeps each action accessible, waiting has Cancel, and the storage message uses error text.

### Services

- [x] Add and edit Web service, including shared URLs. The first tab leads with the URL, exposes format errors, and shows the favicon beside the name.
- [x] Add and edit App service. The second tab includes profile selection and an optional probe URL. Both tabs keep group, health, notes and save controls.
- [x] Service and VPN app pickers. Search, loading, no matches, empty inventory and selection feedback share scrollable results and 48 dp rows.
- [x] Web service details. The mono URL keeps both ends visible, has a full-height copy target and shares the facts layout with App details.
- [x] Probe diagnostics and certificate trust. Disabled, waiting, reachable and failed probes have explicit text. The history has a spoken summary. The trust dialog exposes the full selectable origin and fingerprint.
- [x] App service details. The package, profile, version, VPN, usage and optional linked check reflow. Unavailable actions and removal are visually distinct.
- [x] Missing app, paused profile, removal and Undo. Install and Remove remain separate actions. The confirmation scrolls and Undo uses a legible snackbar action.

### Health and VPN

- [x] Health list, empty, refreshing, up/down/unknown and full quota. The header scrolls with the list, URLs use middle ellipsis and Add check disables at ten.
- [x] Health editor and reorder menu. Add and edit have separate titles, full-width fields and visible validation. Delete and the exact move actions retain their own targets.
- [x] VPN provider, tests, guided confirmation, permissions and failure. Test controls wrap. Confirmation and timer permission explanations can scroll with their actions.
- [x] Schedule list, empty, active, disabled and reorder. The shared section heading and empty message lead into Add schedule.
- [x] Schedule editor. The time field explains its format and the weekday grid reduces its column count as text grows. Delete stays distinct.
- [x] Idle-off. Off, presets, custom time, phone traffic and confirmation use shared setting rows. An invalid custom interval shows the permitted range.
- [x] Quick timers. Duration choices wrap. The active deadline sits under the explanation, and the Home menu exposes the same three durations.
- [x] Event log. Each result sits with its timestamp and latency. Spacing separates events and the empty list has a single message.

### Settings and imports

- [x] Settings index, groups and group editing. Related settings share headings, short descriptions and full-width actions. Names wrap in the add/rename dialog.
- [x] Appearance, including System. The preview uses Home entries, quality marks and the same grid sizing as the directory.
- [x] Theme editor. Palette swatches wrap and announce selection. The preview joins the scroll area in short windows. Rename, duplicate, reset, contrast warnings and deletion stay accessible.
- [x] Connection quality. Threshold fields stack when needed. Tier names use Home’s green through red marks, flat red cross and hollow unknown ring.
- [x] Security and local network access. Lock, delay, missing credentials and permission explanations use shared rows with space for their descriptions.
- [x] Launcher settings. The page distinguishes reading the Home role from the actual default. The chooser, wallpaper and bar options retain their explanations.
- [x] Privacy. Usage access, grant and revoke states retain their descriptions. Clear history and its confirmation use error ink.
- [x] Backup and share. Export, Share and Import are full-width actions. Reading, invalid-file and write errors remain visible through a dialog or snackbar.
- [x] Import preview. Labeled counts reflow, Merge and Replace all wrap, and the destructive replace action retains the app-lock authentication path.
- [x] Flame import. The source, loading, error/VPN action, empty and selectable results use one scroll area with mono middle-ellipsized URLs.
- [x] About. The version uses tabular type and Source code uses the standard action row.

### Verification and device checks

The standalone Kotlin 2.4.21 compiler checked the changed files in bounded batches with the Compose compiler plugin, cached release libraries and SDK 37.2. AAPT2 compiled and linked the resources. All three existing theme JVM tests passed. That earlier pass recorded a deprecation in the detail sheets. The service sheet now uses the pinned Material 3 bottom-sheet state API. Gradle packaging, release shrinking and lint await the maintainer build.

Across the ten built-in palettes, primary, muted, warning and error text have a minimum measured contrast of 4.97:1 on the three opaque surfaces. The lowest label contrast after compositing each wallpaper surface over black and white is 4.67:1. Text on filled accent buttons reaches at least 5.65:1. Quality marks reach 3.28:1 on opaque surfaces and 3.08:1 in the wallpaper calculation. These figures use enabled, steady-state sRGB colors. User-defined palettes retain their editable colors and the contrast warning.

Device checks cover every screen. Compare 1.3× and 2.0× text in portrait, short landscape and tablet split-screen, particularly with the keyboard open over search, pickers and editors. Check RTL navigation, TalkBack order and drag/Undo in all three Home layouts. Check the monochrome work-profile badges, wallpaper and system bars, pressed and disabled states, biometric cancellation, and returns from VPN, launcher-role, usage-access and document pickers.

## Dashboard import and YAML

Homepage, Dashy, Homer and Glance keep their configuration in YAML. Escale reads it with `MiniYaml`
(`domain/MiniYaml.kt`), a small reader written for the subset those files use, instead of adding a YAML
library: snakeyaml-engine would add a dependency for files of a few hundred lines, and the reader never
evaluates tags or merges anchors. Its tests and the parser tests in `DashboardImportTest` use sample
configs with `.home.example` hosts. Heimdall has no export, so its home page HTML is read; Homarr 1.x has
no documented export and is left out.
