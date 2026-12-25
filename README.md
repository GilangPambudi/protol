<div align="center">

# Protol

**Turn an Android phone into an HTTP proxy for your [Tailscale](https://tailscale.com) tailnet.**

[![Latest release](https://img.shields.io/github/v/release/GilangPambudi/protol?style=flat-square&label=Release&color=2E7D32)](https://github.com/GilangPambudi/protol/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/GilangPambudi/protol/build.yml?branch=main&style=flat-square&label=Build)](https://github.com/GilangPambudi/protol/actions/workflows/build.yml)
![Android 10+](https://img.shields.io/badge/Android-10%2B%20(API%2029)-1B7F5C?style=flat-square)
![Go](https://img.shields.io/badge/Go-tsnet%20%2B%20gomobile-00ADD8?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

[Download APK](https://github.com/GilangPambudi/protol/releases/latest) · [How it works](#how-it-works) · [Setup](#setup) · [Building from source](#building-from-source)

</div>

---

Other machines on your tailnet send their traffic to the phone, and it leaves through the phone's own internet connection. A typical use is giving a cloud server a home IP address for sites that block datacenter IPs, such as video downloads from YouTube.

## Why

Doing this today takes two apps on the phone, kept alive together:

1. The Tailscale app, to join the tailnet
2. Termux running a proxy server

If Android stops either one, the proxy is gone. Protol puts both jobs into a single app, and it does not use Android's VPN slot.

## How it works

```mermaid
flowchart LR
    A[Client on your tailnet<br/>server, laptop] -- "HTTP proxy, port 8888<br/>over WireGuard" --> B
    subgraph B[Android phone: Protol]
        direction TB
        C[tsnet node<br/>own tailnet device] --> D[Access filter<br/>allowed nodes, no private IPs]
        D --> E[Outbound dialer]
    end
    E -- "phone's Wi-Fi" --> F[Internet]
```

1. Protol embeds [tsnet](https://tailscale.com/kb/1244/tsnet), Tailscale's Go library, so the app joins your tailnet as its own device with a userspace network stack. No VPN permission is needed.
2. It listens on port **8888 on the tailnet side only**. Nothing is opened on your Wi-Fi or the internet.
3. Each request is checked: the caller must be an allowed node, and the destination must not be a private or local address.
4. Allowed requests go out through the phone's normal connection, so the destination sees the phone's IP.

The core is written in Go and bound to Android with gomobile. The app around it is Kotlin with Jetpack Compose and Material 3 Expressive.

## Features

- Join a tailnet with an auth key; the device keeps its identity across restarts and updates
- HTTP proxy with `CONNECT`, so HTTPS works
- Allow list of tailnet devices that may use the proxy
- Private and local destinations always blocked (10/8, 172.16/12, 192.168/16, 127/8, 100.64/10, link-local)
- Foreground service that survives the screen turning off, with an optional start on boot
- Status screen: running or stopped, tailnet IP, direct or relayed connection, requests today, data served today and all time
- Request log with host, size, duration and result; request contents are never stored
- Self test that shows the exit IP seen from the internet
- Light and dark themes, wallpaper colours, English and Indonesian
- Floating pill navigation bar whose active marker fills the whole tab and slides with your swipe; a classic Material bar is also available
- Updates itself from GitHub Releases: **Settings → Update app** checks the latest release, downloads the APK, verifies its SHA-256 and opens Android's install screen. It never checks on its own.

## Requirements

- Android 10 (API 29) or later
- A Tailscale account and an [auth key](https://login.tailscale.com/admin/settings/keys)
- The phone on Wi-Fi at the location whose IP you want to use

## Setup

1. In the Tailscale admin console, create an auth key.
2. Install the APK from [Releases](https://github.com/GilangPambudi/protol/releases).
3. Open Protol, paste the auth key and pick a device name (default `protol-m23`).
4. Allow notifications and set battery use to **Unrestricted**. On Samsung phones, also add Protol to **Never sleeping apps** in the battery settings.
5. Tap **Join tailnet**, then tick the devices that may use the proxy. With none ticked, every request is refused.
6. In the Tailscale admin console, turn off key expiry for the new device so it never drops off the tailnet.
7. Point your client at the phone's tailnet address:

```bash
curl -x http://protol-m23:8888 https://ifconfig.me
```

```bash
yt-dlp --proxy http://protol-m23:8888 "https://www.youtube.com/watch?v=..."
```

If MagicDNS is off on the client, use the phone's `100.x.y.z` address from the Status screen instead of the name.

## Security

- The proxy is reachable from your tailnet only, never from the local network or the internet.
- Only devices on the allow list can use it.
- Private and local addresses are refused, so tailnet devices cannot reach your home network through the phone.
- The auth key and tailnet state are kept out of Android backups.

## Limitations

- Speed depends on the phone's upload bandwidth and on whether Tailscale finds a direct path. A relayed (DERP) connection is much slower.
- If the phone moves to mobile data, the exit IP becomes the carrier's. Protol can pause itself when that happens.
- Some phone makers stop background apps aggressively. The battery settings in Setup are required, not optional.

## Building from source

Every push is built by [GitHub Actions](.github/workflows/build.yml); a tag `v*`, or a manual run with a `version` input, also publishes a release. To build locally you need Go (the version in `core/go.mod`), the Android SDK and NDK, and JDK 17 or later.

```
core/   Go: tsnet node, HTTP proxy, access filter, bound to Android with gomobile
app/    Kotlin and Compose: foreground service, notification, screens
```

1. Test the core:

```bash
cd core && go test ./...
```

2. Build the core into an Android library:

```bash
cd core
go build -o ../build/gobin/ golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind
PATH="$PWD/../build/gobin:$PATH" ANDROID_NDK_HOME=/path/to/ndk gomobile bind -target=android/arm64 -androidapi 29 -javapkg dev.pambudi.protol -o ../app/libs/protol-core.aar .
```

3. Build the APK:

```bash
./gradlew assembleRelease
```

Without signing secrets the APK is signed with the shared debug key in `signing/`, so each build installs over the previous one. To sign with your own key, set the repository secrets `PROTOL_KEYSTORE_BASE64`, `PROTOL_KEYSTORE_PASSWORD`, `PROTOL_KEY_ALIAS` and `PROTOL_KEY_PASSWORD`.

## Roadmap

1. Core prototype: join the tailnet and serve the proxy (done)
2. Service and security: foreground service, start on boot, network changes, allow list, private address block (done)
3. Interface: Status, Log and Settings screens, onboarding, themes (done)
4. First release, v0.1.0 (done)
5. Long-run testing on a real phone and fixes from it

## Credits

- [tsnet](https://tailscale.com/kb/1244/tsnet) by Tailscale
- [tsnet-android](https://github.com/jacobtabak/tsnet-android) by Jacob Tabak, for running tsnet inside an Android app sandbox. `core/netmon.go` is adapted from it under the BSD 3-Clause license, kept in [third_party/tsnet-android-LICENSE](third_party/tsnet-android-LICENSE).

Protol is not affiliated with or endorsed by Tailscale Inc.

## License

[MIT](LICENSE)
