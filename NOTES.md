# Implementation notes

## Build and validation

- The sandbox has no network, JDK, Kotlin compiler or usable Android build environment. Per `AGENTS.md`, no Gradle command was run. Dependency resolution, Android compilation, the JVM tests, `lintRelease`, R8 and the APK size still require the maintainer's build.
- The project pins AGP 9.5.3, Kotlin Compose/serialization plugins 2.4.21, Compose BOM 2026.11.01 and SDK 36. Kotlin is supplied by AGP; no `org.jetbrains.kotlin.android` plugin is applied. Build with Gradle 9.9.3 and JDK 21. Other allowed library versions are pinned in the version catalog.
- Wrapper scripts/JARs, signing material and binary assets were not generated. Four Geist TTFs and `third_party/geist/LICENSE.txt` appeared as concurrent maintainer-supplied files during implementation and were preserved. Typography dynamically resolves their four specified resource names, falls back when absent, and has a resource-shrinker keep rule.
- Release signing is configured only when all four `BADBOUD_*` credentials are supplied. An unsigned release remains buildable without them. The less-than-4-MB APK target is unmeasured.
- Static checks include XML/TOML parsing, resource-reference and manifest-component checks, dependency review and a scan for unfinished core stubs. JVM test sources cover all seven categories requested by the spec.
- Final static checks passed: 11 XML files, the version catalog, all referenced resources and manifest classes; 38 application Kotlin files and 34 JVM tests are present. Compile-sensitive surfaces still needing the maintainer build are AGP's built-in Kotlin/toolchain DSL and the catalog-pinned Compose/Activity APIs (`PullToRefreshBox`, `PredictiveBackHandler`).

## Assumptions

- Schema version remains 1, as specified. Earlier version-1 documents migrate missing optional fields through defaults; unsupported future versions and invalid/dangling references are rejected before replacement.
- Runtime state is private SharedPreferences containing JSON, separate from `config.json`, as permitted by the spec. Config writes use a synced temporary file and an atomic rename. A malformed existing config is preserved as `config.recovery.json` before defaults are used.
- The source link is assumed to be `https://github.com/kyamoun/badboud-android`; change the `source_url` string if the public repository differs.
- Spring DST gaps move a schedule forward by the gap. Autumn repeated times fire once, using the earlier offset. Calendar schedules recompute in the current time zone. Quick timers use a persisted wall-clock deadline.
- Android reports whether a VPN transport is active, not which third-party provider/tunnel owns it. An existing VPN can therefore satisfy a connect request. Successful intent dispatch is never treated as a confirmed state transition.
- A schedule ON protects idle-off until the next schedule OFF. Manual/fixed-timer disconnect clears that session. Removing/disabling the protecting schedules releases idle protection; missed OFF events are reconciled when alarms are restored.
- Guided providers cannot silently disconnect: an alarm offers their activity through a notification. A guided hard timer consumes its deadline once and logs the required user action, avoiding repeated background prompts. Safe idle-off never disconnects without an answer; denied notifications leave a logged pending prompt rather than silently disconnecting.
- Optional traffic activity uses whole-device counters averaged between idle alarms. It cannot identify individual apps or the precise last packet time, and conservative averaging can keep a busy VPN session alive longer.
- Custom Tabs and external apps do not report an HTTP page-load failure to Badboud. Health checks provide server reachability. Without checks, the VPN suggestion is immediate when enabled, and launch failures also activate it.
- The installed-app picker uses launchable apps and advertised VPN services; Android package visibility and vendor behavior may limit detection. No broad package-query permission is requested.
- Favicon requests accept bitmap formats supported by Android, skip SVG, limit responses to 64 KB and use 4-second connect/read timeouts. A failed host/source is not retried for a day; a changed explicit icon override invalidates its cached source. Successful icons are cached on disk and in bounded memory.

## Verify on a device

- Run `testDebugUnitTest lintRelease assembleDebug assembleRelease`, confirm the exact future toolchain artifacts resolve, verify unsigned and signed release variants, and measure the minified APK.
- Test all four setup steps, skips and later edits; both share intents and `onNewIntent`; SAF import/export with a document provider; Flame checkbox selection/deduplication and VPN recovery; service/group/check deletion and drag ordering.
- Test API 26 and 36, notification denial/revocation, exact-alarm denial/revocation, Doze, battery saver, process death, reboot, package upgrade, time/time-zone changes and OEM background restrictions. No permanent foreground service or background health polling is used.
- Verify Tailscale's primary and legacy broadcasts on installed versions, WireGuard remote-control permission and exact tunnel name, OpenVPN activities/profile extras, app launch/security failures, VPN consent, always-on and lockdown behavior. Guided fallbacks require foreground interaction.
- Verify 10-second system observation windows (twice for Tailscale), receiver `goAsync()` completion on OEMs, and automation event results/latencies. The receiver bounds work to 27 seconds; Android/OEM broadcast execution limits can still interrupt background work.
- Check scheduled overnight protection, overlapping ON/OFF schedules, hard and safe idle-off, Keep 30 min, unanswered prompt replacement, device-traffic counter resets and all 30/60/120-minute fixed timers. Fixed timers must end despite foreground activity or scheduled protection.
- Add the Quick Settings tile: state updates, toggle, provider guidance, timer notification actions and long-press automation settings. Test lock-screen behavior on API 34+.
- Confirm foreground refresh, Home-only 30-second refresh, five-second VPN-change refresh and no background health polling. Test HTTP redirects/status acceptance, unvalidated local networks, failed TLS and offline startup.
- Review all six themes/five accents, dark/light system bars, adaptive columns, compact/list layouts, touch targets, keyboard/insets, font loading, tablet windows and predictive back. No green or teal status colors are used.

## Deliberate omissions

- No wrapper binaries/scripts, keystores, generated fonts/images, actual screenshots or dependency additions. Screenshots are represented by the README placeholder. No core flow is intentionally stubbed.
