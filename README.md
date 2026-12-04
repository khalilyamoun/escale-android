# Escale

Escale is a dashboard for your self-hosted services that lives on your Android phone. Your web links and apps are in one list that opens with no network, so you can find a service and see its status when the server or the VPN is down. It also supports VPN automation: Escale can turn your VPN on when you open a service that needs it, and off after you leave.

## Features

- Keep your services in one list: web links and installed Android apps, including apps from a work profile. Choose a grid, list or compact layout, with groups, pinned services, search and suggestions from what you open.
- Add web links by hand, share them from a browser, or import them from Flame, Homepage, Dashy, Homer, Heimdall, Glance, Homarr 0.x or a bookmarks file.
- See which services answer. Each one is marked Up, Slow, Down, Unknown or Needs the VPN. Service details show latency, TLS details and recent measurements. Add up to ten health checks per setup.
- Keep up to ten setups, such as home and work, each with its own services, groups, VPN, schedules and health checks.
- Put any service on the home screen as its own icon. Tapping it turns the VPN on first when needed, then opens the app or page, and the VPN turns off after you leave.
- Add home-screen widgets for the VPN switch, services, status, a single service and VPN timers.
- Use Escale as your Android Home app for a searchable app drawer and pinned apps. Protect the dashboard with Android biometrics or the device credential.
- Settings → Appearance includes themes and five launcher icons. The default theme uses Geist and cobalt on charcoal.
- Let Escale drive your VPN. It can connect before opening a service, skip the VPN when a web service answers without it, and turn it off after you leave, when idle, on a schedule or after a fixed timer. Control it from the dashboard, a Quick Settings tile or a widget.
- Keep backups flowing over the VPN. With Tailscale or WireGuard, Escale can turn the VPN on once a day for 30 minutes to 2 hours while the phone charges on Wi-Fi unused, so photo and file backups reach your server.
- Export, share and restore a JSON configuration. A restore preview shows what the file contains. Merge and setup-only imports preserve device settings.

## Screenshots

<p>
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_home.png" width="24%" alt="With the VPN off: two services up, Nextcloud down, the rest waiting for the VPN">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_connecting.png" width="24%" alt="A home screen icon turning on the VPN before Jellyfin opens">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_service.png" width="24%" alt="Service details with Turn on VPN and open and Add to home screen">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_automation.png" width="24%" alt="Turning the VPN off one minute after leaving the app">
</p>

The list with the VPN off, a home screen icon connecting, a service's details, and the VPN turning off after you leave. More in the [store screenshots](fastlane/metadata/android/en-US/images/phoneScreenshots). Rendered from a demo setup with `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshot*'`.

## Install

Escale is being prepared for [F-Droid](https://f-droid.org). Until it is listed, download the APK from
[GitHub releases](https://github.com/khalilyamoun/escale-android/releases). F-Droid signs its builds with its
own key, so switching between the GitHub and F-Droid builds needs a reinstall: export your setups first.

## Requirements

Android 8.0 (API 26) or later. Install a supported VPN app if your services need one. Escale also works with services on your LAN or the public internet.

## VPN support

| Provider | What Escale can do | What you may need to do |
| --- | --- | --- |
| Tailscale | Request connect or disconnect by broadcast, then check the VPN state | Sign in and select the tailnet in Tailscale. Escale cannot switch tailnets. If the receiver is unavailable, connect in the app. |
| WireGuard | Request a named tunnel up or down | Enter its exact name, enable remote control in WireGuard and grant tunnel control. |
| OpenVPN for Android | Open the provider’s connect or disconnect activity for a profile | Approve control or select a profile when asked. Background actions may need a notification tap. |
| OpenVPN Connect and other VPN apps | Open the selected app or Android VPN settings | Connect and disconnect there. |
| No VPN | Open local or public services directly | Select No VPN for that setup. |

Android can hide the VPN owner and tunnel name. Escale checks the observed connection and its own session records before it acts. Another app’s VPN, always-on policies, or delayed alarms can affect automation. [Provider details](docs/vpn-providers.md)

## Permissions

| Permission | Use |
| --- | --- |
| `INTERNET` | Read titles, icons, dashboard imports and reachability results from addresses you enter. |
| `ACCESS_NETWORK_STATE` | Read Android’s connection and VPN state. |
| `ACCESS_LOCAL_NETWORK` | Reach LAN services on Android versions that require local network consent. |
| `USE_BIOMETRIC` | Unlock the dashboard with Android’s authentication prompt. |
| `USE_FINGERPRINT` | AndroidX Biometric supports the fingerprint prompt on older Android releases. |
| `PACKAGE_USAGE_STATS` | If you grant usage access, include other apps you open in local suggestions, and notice when you leave an app Escale opened so the VPN can turn off on time. |
| `ACCESS_HIDDEN_PROFILES` | As the default Home app, list apps in profiles that Android makes accessible. |
| `REQUEST_DELETE_PACKAGES` | Open Android’s uninstall confirmation from the app drawer. |
| `RECEIVE_BOOT_COMPLETED` | Restore schedules and redraw widgets after a restart. |
| `SCHEDULE_EXACT_ALARM` | Run VPN timers and schedules on time when you grant exact-alarm access. |
| `POST_NOTIFICATIONS` | Show VPN status, confirmation prompts and guided actions. |
| `com.wireguard.android.permission.CONTROL_TUNNELS` | Ask WireGuard to change the named tunnel. |
| `com.kyamoun.escale.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX restricts internal broadcasts to apps signed with the same key. |

## Privacy

Your configuration stays on your phone. Escale has no account, analytics, ads or servers of its own. It contacts the service, icon, health-check and dashboard addresses you enter. It opens services in your browser or selected app and sends commands to your VPN app on the device. Your configuration leaves the phone only when you choose to export a JSON file or share it.

Automatic requests stay on the scheme, host and port you supplied. Widgets normally read local results. Tapping refresh on a Status widget runs its setup’s checks. Android cloud backup and device transfer are excluded. The Source code and Install actions explicitly open GitHub or the app store in another app. [Full privacy statement](PRIVACY.md)

## Build

Use JDK 21 and Android SDK Platform 37.2. The Gradle wrapper pins 9.9.3. The project uses AGP 9.5.3, Kotlin 2.4.21 and Compose BOM 2026.11.01.

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. For a signed release, set `ESCALE_KEYSTORE` to a private keystore path and provide `ESCALE_KEYSTORE_PASSWORD`, `ESCALE_KEY_ALIAS` and `ESCALE_KEY_PASSWORD` in your environment. Run `./gradlew assembleRelease`. Keep the keystore and signing credentials outside version control. Without all four values, Gradle produces an unsigned release.

Maintainers release with `scripts/release.sh <version>`: it bumps the version, tests, builds, tags `v<version>`,
pushes and attaches the APK to a GitHub release. F-Droid picks up each new tag automatically. See
[docs/fdroid](docs/fdroid/README.md).

## Contributing

Build and test changes locally, then open a pull request. Report security issues privately. [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Code of conduct](CODE_OF_CONDUCT.md)

## License and credits

Escale is free software, distributed under the GNU General Public License v3.0 or later (GPL-3.0-or-later). Geist and Geist Mono are by Vercel and basement.studio and are bundled under the SIL Open Font License 1.1. [GPL-3.0 license](LICENSE) · [Geist license](third_party/geist/LICENSE.txt) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Icon designs](design/logo/README.md)
