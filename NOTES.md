# Implementation notes

## Correctness

- Startup loads configuration and runtime state on an I/O dispatcher. The activity, tile and receivers use the same initialized services. Foreground activity tracking survives removal of the dashboard during app lock. Health polling follows the activity lifecycle and runs at 30-second intervals only on Home.
- VPN state comes from default-route capabilities and a callback for VPN transports. Control requests wait for an observed state, retain pending verification across process death, and support Tailscale’s single legacy retry. The event log records the outcome. Android reports VPN presence across providers and cannot establish which tunnel changed.
- Calendar alarms keep the due occurrence through inexact delivery. If several events became due, the newest determines the action, with OFF winning ties. A spring gap advances by the gap and an autumn overlap uses the earlier offset once. Time and zone changes recalculate the calendar. Relative timers use elapsed-realtime alarms and persisted deadlines.
- Safe prompts replace the previous notification and recheck the prompt and policy before accepting an action. Disabled notifications are logged. A fixed timer takes priority over idle-off. Direct background requests use callbacks and a verification alarm so a receiver can return while the provider responds.
- Services, groups, providers and schedules update the latest config. Title suggestions respect manual edits. Edited checks get fresh results. Flame imports scope group identities to the source and deduplicate URLs. SAF restore streams the backup through the config serializer so a large exported directory can be imported again. Favicon caches distinguish source URLs sharing a host.
- The tile, alarm and notification actions use immutable pending intents. With idle-off enabled, a separate explicit network callback lets Android wake the private receiver when an external VPN connects. Its pending intent is mutable so Android can supply the network handle, which the receiver checks against current capabilities. Only the launcher/share/tile-preferences activity and the permission-protected tile service are exported. Package visibility includes launchable apps, known providers and VPN services.

## App lock

The schema remains version 1. Missing security settings decode to disabled with an immediate timeout. Enrollment requires successful local authentication. Restoring JSON retains the receiving device’s security settings. Process death requires fresh authentication. Rotation retains the current session, and the background grace period uses a monotonic clock.

The activity applies `FLAG_SECURE` before loading the dashboard and keeps it while app lock is enabled. This protects any frame Android might capture for Recents, including the last unlocked frame. Screenshots are blocked while the dashboard is open. Share and tile navigation wait behind the same gate. Notification actions operate independently.

Biometric is the sole new direct dependency. A Gradle constraint keeps its transitive Fragment at 1.3.6 or later. The installed Activity 1.12.4 lint rule requires Fragment 1.3+ for permission and document launchers because earlier FragmentActivity versions mishandle their request codes.

Android 11 and later use strong biometrics or the device credential. The Android 8–10 path uses Biometric 1.1.0’s non-crypto weak biometric default and its legacy credential fallback. A credential must be configured to enable the lock. If it is removed after enrollment, set a device credential again to unlock Badboud.

## Unslop pass

| Screen | Changes |
| --- | --- |
| Setup | The first step uses the launcher mark and a provider test. Import choices share one alignment. The appearance preview uses Home’s service rows. A single footer carries navigation. |
| Home | Names, endpoints and group totals align on ruled rows. Geist Mono carries hosts and counts. A single provider control changes with VPN state, with the timer next to it. Pull to refresh and the overflow menu share the same refresh action. |
| Add or edit service | URL and name lead, with an icon preview. A new-group field appears on selection. Manual names survive late metadata responses. |
| Health | Status, endpoint, latency and change time use consistent positions. Short labels and restrained status colors keep failed checks easy to find. |
| VPN and automation | Provider tests, timers and schedules have distinct controls. Weekdays follow the active locale. Log entries show trigger, result, time and latency. |
| Settings and Flame | Field/value rows replace outlined choice buttons. Security holds the lock controls. Backup actions share one column. Flame uses a selectable service list and clears results when the source changes. |
| Lock | A centered cobalt mark and one Unlock button sit on a plain background. The dashboard leaves the composition while locked. |

All six themes use cobalt for the accent. Legacy accent values still decode. Status uses cobalt for up, red for down, amber for degraded and grey for unknown. The screen work follows *Unslop* by Damir Sokolovsky (CC BY 4.0).

## Icon

Register, concept A, stacks two mirrored `bd` pairs on a 16-unit grid. The foreground fits inside the adaptive icon’s 66 dp safe circle. API 33 adds the monochrome layer. Setup, lock and the white small notification icon use the same paths. [Three concepts and rationales](design/logo/README.md)

## Offline verification

- Kotlin 2.4.21 with the serialization plugin and JUnit 4.13.2 ran all 45 domain tests successfully. These cover lock delays, old config defaults, shared IPv6 links, schedule collisions and DST, idle policy, health status, banners and Flame imports.
- The Kotlin and Compose compiler checked the non-biometric application sources against the installed Android 37.2 SDK and cached AndroidX dependencies. A separate whole-source type check used temporary API stand-ins for the two unavailable libraries. AAPT2 compiled and linked the app resources. Standalone 9.5.3 lint with the cached release model and AndroidX/Compose rules reported **0 errors and 9 warnings**. The targeted checks for the original report and pending-intent mutability passed. Manifest/resource version warnings and SharedPreferences style suggestions remain. The cached model predates the biometric dependency. The adaptive icon and concept art were checked at small sizes. The supplied concept-sheet script produced SVG, which was rendered to PNG with the local SVG renderer after Chrome could not take the screenshot.
- AndroidX Biometric 1.1.0 and its Fragment dependency were absent from the offline cache. Dependency resolution, the prompt on API 26–29 with the platform activity theme, R8 and APK size require the maintainer’s Gradle build and device testing.

## Verification on devices

- Build with SDK 37.2, run the unit tests and release lint, then check the signed and unsigned R8 builds and measure the release APK.
- Test API 26–29 with fingerprint plus PIN and with a credential alone. Test API 30+ with strong biometrics, a credential, cancellation, biometric lockout and a device without a secure lock. Rotate during authentication. Test all four delays, cold starts, process death, screen-off, Recents, shared URLs, SAF return and tile long-press while locked.
- Exercise Tailscale primary and legacy actions, WireGuard permission and remote control, and both OpenVPN apps. Check an external VPN, split tunnels, always-on policy, rapid conflicting commands, and provider launches from the tile on both sides of API 34.
- Verify hard and safe idle-off, Keep 30 min, unanswered and stale prompts, traffic counter resets, fixed timers and the 22:00–14:00 scheduled session. Repeat under Doze, notification denial, exact-alarm denial, reboot, process death, time changes and timezone changes.
- Verify Android 17 LAN permission, local-only Wi-Fi, Share, SAF, Flame selections, icon overrides, Home-only polling and drag ordering. Check small screens, large text, tablets, alternate themes, TalkBack and adaptive/themed launcher masks.
