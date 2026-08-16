# Unciv Local Server

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![CI](https://github.com/DuoRampant/unciv-local-server/actions/workflows/ci.yml/badge.svg)](https://github.com/DuoRampant/unciv-local-server/actions/workflows/ci.yml)

A zero-dependency Android app that turns any phone into a **local multiplayer
server for [Unciv](https://github.com/yairm210/Unciv)** — no internet, no
cloud, no account required. Perfect for LAN games with friends over a Wi-Fi
hotspot.

The app embeds a small, hardened HTTP server that speaks the same protocol the
official Unciv clients already use. Players on the hotspot simply point their
Unciv app at the host's address and join the game as if it were hosted on any
public server.

---

## Why this exists

Unciv's online multiplayer is built around a very simple contract: the game
serializes each save file, gzip+base64-encodes it, and PUTs/GETs it from a plain
HTTP endpoint. There is no dedicated game server to install — the *server* is
just a file store.

Public servers work fine, but they require internet access for every player.
This project packages a **self-contained, private file store** that runs
directly on the host's phone, so a group can play anywhere there is a Wi-Fi
hotspot — a road trip, a park, a classroom, a blackout.

## Feature highlights

| Feature | Description |
| --- | --- |
| **Zero dependencies** | Pure Java + NanoHTTPD, vendored in-tree. No Gradle, no Kotlin, no AndroidX. |
| **Small footprint** | The whole APK is ~45&nbsp;KB and needs no runtime permissions beyond the essentials. |
| **Battery-friendly** | Runs as a foreground service with a partial wake lock so games survive screen-off. |
| **LAN-friendly** | Registers a `specialUse` foreground-service type (Android 14+) and allows cleartext HTTP, which the Unciv client requires. |
| **Multiplayer-ready** | Implements Unciv APIv1 (`/isalive`, `/files/*`) — saves, previews, and connection checks all work out of the box. |
| **Safe by default** | Strict filename whitelist (no path traversal), per-upload size cap, atomic writes, and no auth surface to attack. |
| **Easy to manage** | On-device dashboard shows status, shareable server addresses, live connection test, and save-file management. |

## Requirements

- **Android 7.0 (API 24) or newer** on the host phone.
- The official **Unciv** app on every player's device (Android, iOS, or desktop).
- A **Wi-Fi hotspot** (or any network that lets all players reach the host).

## Quick start

1. Install `UncivLocalServer.apk` on the host phone and open it.
2. Turn on the host's **Wi-Fi hotspot**.
3. Press **Start server**.
4. Share the displayed address (e.g. `http://192.168.43.1:8080`) with the players.
5. On each device open **Unciv → Options → Multiplayer → Server address**, enter
   the address, and press **Check connection to server**.
6. Host a new **Online Multiplayer** game in Unciv and share the game ID — or
   join an existing game ID under **Main Menu → Multiplayer → Add multiplayer
   game**.

> The host device runs the server *and* its own Unciv client; the two coexist
> fine because the app serves over plain HTTP on the local interface.

See [docs/hotspot-setup.md](docs/hotspot-setup.md) for a step-by-step walkthrough
and troubleshooting.

## How it works

```
┌──────────────┐   http://192.168.43.1:8080    ┌──────────────────┐
│  Unciv app   │ ────────────────────────────► │  Unciv Local    │
│  (each phone)│    PUT/GET /files/{gameId}    │  Server (host)  │
└──────────────┘    GET    /isalive            └──────────────────┘
        │               gzip+base64 JSON             │
        └───────────────────────────────┐            │
                             store in MultiplayerFiles/ │
```

- The host runs a **foreground service** (`UncivServerService`) that owns the
  HTTP server and holds a partial wake lock.
- Save files are stored atomically in the app's private `MultiplayerFiles`
  directory, so a crash mid-write never corrupts a game.
- The server reports **no auth and no chat** (`authVersion:0`, `chatVersion:0`),
  which is exactly what makes LAN play password-free.

The protocol details are documented in [docs/protocol.md](docs/protocol.md), and
the code layout in [docs/architecture.md](docs/architecture.md).

## Building from source

The project builds with nothing but the **Android SDK command-line tools** and
a JDK — no Gradle wrapper, no Android Gradle Plugin, no downloads on your
machine beyond the SDK itself.

### Prerequisites

- JDK 17 or newer
- Android SDK with **build-tools 35.0.0** and **platform android-35**
  (env: `ANDROID_SDK_ROOT`, or the default `~/Android/Sdk`)

### Build the APK

```bash
./build.sh          # produces ./UncivLocalServer.apk
```

The pipeline (mirroring what AGP does under the hood):

```
aapt2 compile+link → javac (-source/-target 8, bootclasspath = android.jar)
                  → d8 (min-api 24, release)
                  → zip (inject classes.dex)
                  → zipalign (4-byte)
                  → apksigner (debug keystore)
```

### Run the protocol test (no device needed)

```bash
./scripts/run_protocol_test.sh
```

This compiles just the server handler + NanoHTTPD on the JVM and exercises the
exact wire protocol the Unciv client uses: feature negotiation, byte-exact
round trips, 404s, 400s, 413s, and concurrent clients.

## Project layout

```
app/src/main/
├── AndroidManifest.xml                  # permissions, FGS type, cleartext
├── java/com/uncivserver/app/
│   ├── UncivHttpServer.java             # the APIv1 HTTP handler
│   ├── UncivServerService.java          # foreground service + wake lock
│   ├── MainActivity.java                # on-device dashboard
│   └── NetworkUtils.java                # hotspot address discovery
├── res/                                 # resources (notification icon, strings)
└── third_party/fi/iki/elonen/           # vendored NanoHTTPD 2.3.1 (BSD-2-Clause)
test/ProtocolTest.java                   # JVM protocol conformance tests
scripts/run_protocol_test.sh             # test runner
build.sh                                 # Gradle-free APK build
docs/                                    # architecture, protocol, hotspot guides
```

## Security considerations

This is a **trusted-LAN tool**, not a hardened internet server. Design choices:

- The server binds `0.0.0.0` so hotspot clients can connect, but it exposes
  **no endpoints beyond the file store** — no shell, no auth, no directory
  listing.
- Filenames are validated against `^[A-Za-z0-9._-]{1,128}$`, which blocks path
  traversal and URL tricks.
- Uploads are capped at **100&nbsp;MB** and written atomically (tmp + rename).
- The app runs with the **minimum permission set**:
  `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `WAKE_LOCK`,
  `POST_NOTIFICATIONS`, and the two foreground-service permissions.

If you intend to expose this beyond a trusted network, see
[SECURITY.md](SECURITY.md).

## Contributing

Bug reports, feature ideas, and pull requests are welcome. Please read
[CONTRIBUTING.md](CONTRIBUTING.md) first.

## License

This project is licensed under the **MIT License** — see [LICENSE](LICENSE).
NanoHTTPD is redistributed under the BSD 2-Clause license; see [NOTICE](NOTICE).

---

<div align="center">
  <em>Made with ☕ for LAN games. Not affiliated with the Unciv project.</em>
</div>
