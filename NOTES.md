# Implementation notes

## Correctness

- Startup loads configuration and runtime state on an I/O dispatcher. The activity, tile and receivers use the same initialized services. Foreground activity tracking survives removal of the dashboard during app lock. Health polling follows the activity lifecycle and runs at 30-second intervals only on Home.
- VPN state comes from default-route capabilities and a callback for VPN transports. Control requests wait for an observed state, retain pending verification across process death, and support Tailscale’s single legacy retry. The event log records the outcome. Android reports VPN presence across providers and cannot establish which tunnel changed.
- Calendar alarms keep the due occurrence through inexact delivery. If several events became due, the newest determines the action, with OFF winning ties. A spring gap advances by the gap and an autumn overlap uses the earlier offset once. Time and zone changes recalculate the calendar. Relative timers use elapsed-realtime alarms and persisted deadlines.
- Safe prompts replace the previous notification and recheck the prompt and policy before accepting an action. Disabled notifications are logged. A fixed timer takes priority over idle-off. Direct background requests use callbacks and a verification alarm so a receiver can return while the provider responds.
- Services, groups, providers and schedules update the latest config. Title suggestions respect manual edits. Edited checks get fresh results. Flame imports scope group identities to the source and deduplicate URLs. SAF import reads the JSON stream off the main thread, migrates its document version and validates references before presenting it. Favicon caches distinguish source URLs sharing a host.
- The tile, alarm and notification actions use immutable pending intents. With idle-off enabled, a separate explicit network callback lets Android wake the private receiver when an external VPN connects. Its pending intent is mutable so Android can supply the network handle, which the receiver checks against current capabilities. External entry points are the dashboard activity, the optional HOME alias and the permission-protected tile service. Package visibility includes launchable apps, known providers and VPN services.

## App lock

Schema 2 migrates version 1. Missing security settings decode to disabled with an immediate timeout. Enrollment requires successful local authentication. Merge retains local security settings. Replace all imports the lock preferences and authenticates before enabling a lock on an unlocked configuration. Process death requires fresh authentication. Rotation retains the current session, and the background grace period uses a monotonic clock.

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

Graphite retains the original cobalt accent. The screen work follows *Unslop* by Damir Sokolovsky (CC BY 4.0).

## Theme engine

Ten built-in themes provide complete palettes and display defaults. The Android System choice resolves to Graphite or Paper. Version 1 migration preserves the selected palette, grouping, layout, column count and icon treatment. Older releases rendered a fixed accent, so migration uses the matching built-in’s accent.

The editor previews the service entries used on Home. Controls for an editable theme use Graphite or Paper so a low-contrast trial remains reversible. AA checks use opaque sRGB values for primary, muted, warning and error text on the background and both surfaces, plus the text on the accent. Wallpaper contrast also depends on the image behind the activity.

On a device, try the ten themes with small and large text. Check Terminal’s type, the four icon treatments with opaque and transparent favicons, the System choice across a dark-mode change, the live preview while entering hex colors and the low-contrast warning. Rotate with a color field focused. Export several renamed custom themes, restore them and confirm the selected theme, corners and layout survive.

## Icon

Register, concept A, stacks two mirrored `bd` pairs on a 16-unit grid. The foreground fits inside the adaptive icon’s 66 dp safe circle. API 33 adds the monochrome layer. Setup, lock and the white small notification icon use the same paths. [Three concepts and rationales](design/logo/README.md)

## Storage and measurements

- The previous committed pass built on the maintainer machine with 45 passing JVM tests, release R8 and zero lint errors. The current pass retains the pinned toolchain and adds no dependencies.
- Merge preserves current single-value settings and order. A colliding group/check/service ID receives a fresh ID and its imported references follow. Checks beyond the ten-check limit are skipped and affected imported services have no linked check. Backup does not transfer launcher role, usage access or biometric enrollment. Profile serials refer to the originating device, so a restored pin can be unavailable on another device.
- The event and probe journals live in Android’s private no-backup directory. Clearing usage history also advances the external-event cursor, so previous events stay cleared.
- The probe route uses Android’s default network for this UID. Split-tunnel policy can route individual destinations differently. The resolved address is a DNS answer for the probed hostname. Android’s HTTP API does not expose the selected peer address. Android usage events also do not provide past route context. Badboud leaves those event fields unknown.
- The quality thresholds deliberately use an OR for the Bad tier. A slow endpoint with little packet loss can stay Bad. The two-failure override takes priority. An HTTP 503 can be reachable while its linked health check is down.

## Offline checks for this pass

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
- Verify hard and safe idle-off, Keep 30 min, unanswered and stale prompts, traffic counter resets, fixed timers and the 22:00–14:00 scheduled session. Repeat under Doze, notification denial, exact-alarm denial, reboot, process death, time changes and timezone changes.
- Verify Android 17 LAN permission, local-only Wi-Fi, Share, SAF, Flame selections, icon overrides, Home-only polling and drag ordering. Check small screens, large text, tablets, alternate themes, TalkBack and adaptive/themed launcher masks.


## Follow-up device checks

- Enable and decline the home role on API 26–28 and API 29+. Reopen settings to verify the actual default. Test the normal task in Recents and the HOME task outside Recents. Press Home over a drawer, nested dialog, service sheet and edit mode. Verify that Back at the launcher root stays home.
- From a locked launcher, try Apps, dialer and emergency dialer without completing a call. Test credential fallback after biometric lockout, cancellation, removal of device credentials and work-profile pauses. Test screen rotation, fold/unfold, multi-window, process death and font scaling with the drawer and editor open.
- On a disposable debug install, corrupt the private config and cold-start the HOME alias. Verify the empty directory, usable drawer and archived original file.
- Verify badged work apps, live installs/removals, cross-profile launch/app-info policies, system uninstall confirmation, transient system bars and wallpaper on a real launcher. Compare restored dock entries on a second device with different profile serials.
- Open services from Home and suggestions and apps from the drawer, search and dock. Verify MRU cold start, above-dock exclusions, a block, usage-access denial/revocation and clear history. Export and inspect the JSON for preferences and the absence of events/probes. Try SAF and Share import, local lock enrollment, malformed backups, duplicate URLs/IDs and colliding theme names.
- Drag across group headers in grid, list and compact layouts, including an empty group. Let a health refresh finish during a drag. Try edge scrolling, orientation change, Undo and TalkBack move actions. Repeat on the dock, checks and schedules. Reopen the process and verify order.
- Probe a 200, 401, 503, HEAD-405, redirect chain, TLS failure, DNS failure and timeout. Test two consecutive misses, a successful recovery, expired/soon-expiring certificates and optional LAN permission. Cross-check threshold edits, VPN changes and the work performed while locked, screen-off or outside Home.
