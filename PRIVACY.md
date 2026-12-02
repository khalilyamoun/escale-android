# Privacy

Your configuration stays on your phone. Escale has no account, analytics, ads or servers of its own. It contacts the service, icon, health-check and dashboard addresses you enter. It opens services in your browser or selected app and sends commands to your VPN app on the device. Your configuration leaves the phone only when you choose to export a JSON file or share it.

## Network requests

| Action | What the destination receives |
| --- | --- |
| Add, share in or display a web service | Escale can request the page to read its title and icon while you edit the address, including before saving. For icons it tries an explicit icon address, or the site’s apple-touch-icon, an icon linked from its HTML, then its favicon. Images are cached locally. |
| Probe a service | Escale sends an HTTP HEAD request. A server that rejects HEAD or closes it early can receive a GET with a one-byte range. An untrusted HTTPS certificate can trigger a second TLS handshake with that endpoint to inspect its fingerprint. Android resolves the host, and Escale can request a DNS result to show in service details. |
| Open a web service | With **Skip it when reachable** on, Escale may first send the same HEAD request as a probe to the service you tapped, to see whether it answers without the VPN. |
| Run a health check | Escale sends a GET to the check URL and reads its response status. It does this when the dashboard is visible or you request a refresh. A Status widget’s refresh runs health checks and service probes for its bound setup. |
| Import from a dashboard | For Flame, Escale reads `api/apps` and `api/categories` beneath the address you enter. For Homepage, Dashy, Homer and Heimdall it reads `api/services`, `conf.yml`, `assets/config.yml` or the home page at that address. Files you pick are read on the phone. You choose which services to save after the preview. |

Servers see normal connection information such as your IP address and the requested path and query. HTTP sends requests in cleartext. For automatic redirects and HTML icon links, Escale permits only the original scheme, host and port. You can enter an icon URL on a different host yourself. Health checks evaluate the first response. Android can send hostname lookups to its configured DNS resolver and route HTTP or HTTPS through a system-configured proxy or VPN. Escale uses Android’s trust settings for HTTPS, with optional certificate pins for individual service probes.

## Other apps on the phone

- Opening a service passes its URL to a browser, Custom Tab or selected Android app, or launches an installed app directly. The receiving app handles its own network traffic, including redirects and page resources.
- VPN control goes through Android intents to the chosen VPN app or system settings. WireGuard receives its tunnel name and OpenVPN for Android can receive its profile name. The provider handles the tunnel and its own network connections.
- **Source code** opens GitHub in a browser. **Install** on a missing app opens an Android marketplace with the package name, with a browser fallback to `play.google.com`. These actions run when you choose them.
- Android’s sharesheet receives setup names and IDs for Direct Share. Its launcher can display widgets with setup names, service names, icons and status. Routine widget redraws read cached data. Settings → Security can hide service names and icons in widgets when app lock is enabled.
- Copy sends the selected service URL to Android’s clipboard. Share link and Share status pass the chosen URL or a short connectivity summary to the sharesheet. The receiving app handles what you send.

## Storage, backups and exports

Configuration, cached icons, probe samples, health results, usage history and the automation log are stored in the app’s private storage. If you grant Android usage access, Escale also uses local app-opening events to rank suggestions and to notice when you leave an app it opened, so the VPN can turn off on time. These events are read on the phone and never stored or sent. Clear usage history in Settings → Privacy.

Android app backup is disabled. Cloud backup and device-to-device transfer rules exclude app data. Export writes a JSON document to the location you select, which can be a cloud-backed document provider. Share configuration grants read access to a temporary copy through Android’s sharesheet. Import reads only the selected file.

The JSON includes service URLs, notes, VPN names and settings, schedules, pins, themes and the app icon choice. URLs and notes may contain credentials. Local histories, measurement samples, Android permissions, widget bindings and active VPN sessions stay out of the file.
