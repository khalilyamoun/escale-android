# VPN providers

Providers are registered in `VpnRegistry.kt`; each implementation owns its intents and fallback behavior. `VpnStateMonitor` reads Android `ConnectivityManager` networks and `TRANSPORT_VPN`; sending an intent is never treated as proof that a VPN connected.

## Tailscale

Package `com.tailscale.ipn`. Explicit receiver component `com.tailscale.ipn/com.tailscale.ipn.IPNReceiver`:

| Operation | Primary action | Legacy action |
| --- | --- | --- |
| Connect | `com.tailscale.ipn.CONNECT_VPN` | `com.tailscale.ipn.VPN_CONNECT` |
| Disconnect | `com.tailscale.ipn.DISCONNECT_VPN` | `com.tailscale.ipn.VPN_DISCONNECT` |

Escale waits up to ten seconds for the requested system state after the primary action. If it does not change, the alternate action is sent once, followed by another wait. Security errors, absent receivers and unchanged state lead to a guided launch. A background request offers the launch through a notification, because Android restricts background activity starts. Sign-in, VPN consent, always-on mode and provider version can require user interaction.

## WireGuard

Package `com.wireguard.android`. Package-scoped broadcasts:

- `com.wireguard.android.action.SET_TUNNEL_UP`
- `com.wireguard.android.action.SET_TUNNEL_DOWN`

Both carry the string extra `tunnel`, exactly matching the configured tunnel name. The manifest declares `com.wireguard.android.permission.CONTROL_TUNNELS`. Escale needs the tunnel-control permission. The user must also enable **Allow remote control apps** in WireGuard's advanced settings. If no state change occurs within ten seconds, the guided fallback explains this requirement. A missing tunnel name also goes to guided configuration. Android's global VPN transport cannot identify which WireGuard tunnel is up.

## OpenVPN for Android

Package `de.blinkt.openvpn`. These endpoints are **activities**, not receivers:

- Connect: `de.blinkt.openvpn.api.ConnectVPN`, with string extra `de.blinkt.openvpn.api.profileName` set from the profile/tunnel field when supplied.
- Disconnect: `de.blinkt.openvpn.api.DisconnectVPN`.

The provider is Guided. In the foreground Escale can launch the activity; background alarms present a notification action. The provider may ask for API authorization or profile selection. These activities and the global VPN state must be checked on a device with the installed provider version.

## OpenVPN Connect

Package `net.openvpn.openvpn`. Guided: launch the provider, then connect or disconnect there. No undocumented toggle API is assumed.

## Other app / any VPN

Guided: launch the selected package. The picker lists visible launchable apps and prioritizes apps advertising `android.net.VpnService`. If no chosen app can be launched, open `Settings.ACTION_VPN_SETTINGS`. Package visibility is declared narrowly for known packages, launchable activities and VPN services; no `QUERY_ALL_PACKAGES` permission is used.

## None

No VPN controls or automation are shown. Changing the provider does not disconnect a VPN that another app owns.

## Shared behavior

- Direct operations wait for system state, and log their result and latency. A provider can fall back to Guided if remote control is unavailable.
- Guided operations use an activity from the foreground or a notification action from a receiver. A user-initiated tile request can open the provider with `startActivityAndCollapse`. A pending intent requests user interaction; it does not imply a successful toggle.
- An active VPN may belong to another provider. Android does not expose provider identity through `NetworkCapabilities`. Always-on or lockdown policies can prevent disconnecting. Escale reports observed outcomes rather than overriding those policies.
- VPN state changes request a Home health refresh after five seconds. There is no background health polling.
- The Quick Settings tile reads the same system state and opens automation settings on long-press. A tap connects for 30 minutes when off, or disconnects when on. Long-press opens VPN & automation, which has 30/60/120 minute timers. The automation notification offers 30/60/120 minute timer actions to reset or extend that deadline.
- Background receivers dispatch the request and return. A network callback verifies the result, with a ten-second timeout and a persisted verification alarm. Doze or inexact delivery can delay a fallback after process death.
- With idle-off enabled, a system network callback can wake the private receiver for an externally connected VPN. The receiver checks the supplied network’s current capabilities before arming an alarm.
- Simultaneous schedule events prefer OFF. Late delivery applies the latest due event, including overnight boundaries. A fixed timer temporarily takes priority over idle-off.
- Runtime events persist in a separate private SharedPreferences JSON value as a fifty-entry ring buffer. Schedules and idle deadlines are restored on boot, package replacement, time/time-zone changes and config changes. After a wall-clock change the calendar uses the new local time. Fixed timers use elapsed-realtime alarms and keep their remaining duration across clock adjustments during the same boot.

Provider behavior depends on the installed version and Android policy. The [specification](spec.md) describes the contract and the [development notes](development-notes.md) list the device checks.
