# Protol

**Proxy protocol.** One Android app that turns a phone into an HTTP proxy for your [Tailscale](https://tailscale.com) tailnet.

Other machines on your tailnet send their traffic to the phone, and it leaves through the phone's own internet connection. A typical use is giving a cloud server a home IP address for sites that block datacenter IPs, such as video downloads from YouTube.

> **Status: in development.** No release yet. The first APK will be published on the [Releases](https://github.com/GilangPambudi/protol/releases) page.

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

## Features (version 1)

- Join a tailnet with an auth key; the device keeps its identity across restarts and updates
- HTTP proxy with `CONNECT`, so HTTPS works
- Allow list of tailnet devices that may use the proxy
- Private and local destinations always blocked (10/8, 172.16/12, 192.168/16, 127/8, 100.64/10, link-local)
- Foreground service that survives the screen turning off, with an optional start on boot
- Status screen: running or stopped, tailnet IP, direct or relayed connection, requests today
- Request log with host, size, duration and result; request contents are never stored
- Self test that shows the exit IP seen from the internet
- Light and dark themes, wallpaper colours, English and Indonesian

## Requirements

- Android 10 (API 29) or later
- A Tailscale account and an [auth key](https://login.tailscale.com/admin/settings/keys)
- The phone on Wi-Fi at the location whose IP you want to use

## Setup

1. In the Tailscale admin console, create an auth key.
2. Install the APK from [Releases](https://github.com/GilangPambudi/protol/releases).
3. Open Protol, paste the auth key and pick a device name (default `protol-m23`).
4. Allow notifications and set battery use to **Unrestricted**. On Samsung phones, also add Protol to **Never sleeping apps** in the battery settings.
5. In the Tailscale admin console, turn off key expiry for the new device so it never drops off the tailnet.
6. Point your client at the phone's tailnet address:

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

Builds run on GitHub Actions. To build locally you need:

- Go (version pinned in `core/go.mod`)
- [gomobile](https://pkg.go.dev/golang.org/x/mobile/cmd/gomobile)
- Android SDK and NDK, JDK 17

Planned layout:

```
core/   Go: tsnet node, HTTP proxy, access filter (built into an AAR with gomobile)
app/    Kotlin and Compose: service, notifications, screens
```

## Roadmap

1. Core prototype: join the tailnet and serve the proxy
2. Service and security: foreground service, start on boot, network changes, allow list, private address block
3. Interface: Status, Log and Settings screens, onboarding, themes
4. Polish and first signed release

## Credits

- [tsnet](https://tailscale.com/kb/1244/tsnet) by Tailscale
- [tsnet-android](https://github.com/jacobtabak/tsnet-android) by Jacob Tabak (BSD 3-Clause), for running tsnet inside an Android app sandbox

Protol is not affiliated with or endorsed by Tailscale Inc.
