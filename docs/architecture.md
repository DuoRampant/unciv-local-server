# Architecture

This page explains how the app is structured and why. It assumes familiarity
with the Unciv protocol described in [protocol.md](protocol.md).

## Design goals

1. **Zero third-party runtime code beyond NanoHTTPD.** No Gradle, no AGP, no
   Kotlin, no AndroidX, no coroutines. The project builds with raw SDK tools
   (`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`) so it stays trivially
   auditable and fast to rebuild.
2. **The server is pure JVM.** The HTTP handler has no Android dependencies, so
   it can be exercised by a plain JVM test suite with zero emulation.
3. **Fail safe.** Path traversal, oversized uploads, crashes mid-write, and
   keep-alive corruption are all handled defensively.

## Components

```
┌────────────────────────────────────────────────────────────┐
│ MainActivity (dashboard UI)                                │
│   - start/stop service  - port setting  - test connection  │
│   - copy/share address  - save-file manager                │
└──────────────┬─────────────────────────────────────────────┘
               │ startForegroundService / startService
┌──────────────▼─────────────────────────────────────────────┐
│ UncivServerService (android.app.Service)                   │
│   - owns server lifecycle  - partial wake lock             │
│   - foreground notification (status + address)             │
└──────────────┬─────────────────────────────────────────────┘
               │ owns
┌──────────────▼─────────────────────────────────────────────┐
│ UncivHttpServer (extends NanoHTTPD)                        │
│   - routes /isalive, /files/*, /                           │
│   - filename whitelist, size cap, atomic writes            │
└──────────────┬─────────────────────────────────────────────┘
               │ persists to
               ▼
        <app-private>/MultiplayerFiles/
```

### `UncivHttpServer`

The heart of the app. It extends `fi.iki.elonen.NanoHTTPD` and overrides a
single dispatch point, `serve(IHTTPSession)`, to route requests:

| URI | Handling |
| --- | --- |
| `/isalive` | returns the fixed JSON feature set |
| `/files/<name>` | PUT / GET / DELETE against `MultiplayerFiles/` |
| `/` | human-readable index page for debugging in a browser |

Key implementation details:

- **Payloads stay opaque.** The server never touches gzip or base64; it reads
  and writes raw bytes. This keeps it compatible with every Unciv version.
- **`readRequestBody`** works with NanoHTTPD's body handling: bodies over 1 MB
  are spilled to a temp file (path in the `files` map under `content`), smaller
  ones arrive inline as `postData`. The temp file is deleted by NanoHTTPD's own
  temp-file manager after the response.
- **Rejected bodies force `Connection: close`.** If a `PUT` is refused before
  its body is read, the response advertises `Connection: close`. Otherwise the
  unread bytes would poison the next keep-alive request on the same socket.
- **Atomic writes** via `<name>.tmp` + `rename`, with an `fsync` before the
  rename, so a power loss never leaves a truncated save in place.

### `UncivServerService`

A `START_STICKY` foreground service. It:

- reads the port from `SharedPreferences` (default `8080`);
- acquires a `PARTIAL_WAKE_LOCK` so the CPU stays on while the screen is off;
- posts an ongoing notification with the current status and the first reachable
  URL;
- restarts the HTTP server if the port changes while running.

It declares `foregroundServiceType="specialUse"` with the
`PROPERTY_SPECIAL_USE_FGS_SUBTYPE` property to satisfy Android 14+ policy for
non-system foreground services, and `stopWithTask` is intentionally not set so
the server survives the task being swiped away.

### `MainActivity`

A programmatic UI (no layout XML) so the whole screen is easy to audit:

- **Start/Stop** toggles the service.
- **Port** field (1–65535) with Save, which hot-restarts the service.
- **Test connection** performs `GET /isalive` against `127.0.0.1` on a
  background thread and reports the result on the main thread.
- **Copy / Share** exports the reachable server URLs.
- **Save manager** lists files in `MultiplayerFiles/` (excluding `.tmp`) and
  long-press deletes them.
- On API 33+ it requests `POST_NOTIFICATIONS` at startup so the foreground
  notification is visible.

### `NetworkUtils`

Enumerates non-loopback IPv4 addresses via `NetworkInterface` and derives the
`http://<ip>:<port>` URLs to advertise. When the host's hotspot is active, the
gateway address (classically `192.168.43.1` on stock Android) appears here.

## Build pipeline

`build.sh` replicates a standard AGP build with command-line tools:

```
aapt2 compile (res/*)         → res.zip (flattened, compiled resources)
aapt2 link --manifest --java  → unsigned.apk + generated R.java
javac -source/-target 8
      -bootclasspath android.jar → classes.jar
d8 --min-api 24 --release     → classes.dex
zip -j                        → inject classes.dex into the APK
zipalign -f 4                 → aligned.apk
keytool + apksigner           → signed UncivLocalServer.apk
```

Notes:

- `-source/-target 8` is required because modern `javac` forbids overriding the
  boot classpath for targets ≥ 9; compiling against `android.jar` via
  `-bootclasspath` is what keeps Java-API misuse out of the APK.
- `R.java` is generated by `aapt2 link --java` and compiled with the app
  sources.
- The debug keystore is created on first build and reused, so signatures remain
  stable across rebuilds (important for incremental installs on a device).

## Testing strategy

- **`test/ProtocolTest.java`** is a plain JVM program. It compiles
  `UncivHttpServer` + `NanoHTTPD` (no `android.jar`) and drives them over a real
  socket with `HttpURLConnection`, exactly like the Unciv Android client does.
  It covers feature negotiation, byte-exact round trips, missing files, deletes,
  invalid names (including encoded path traversal), oversize uploads, and
  concurrent clients.
- The Android shell (`Service`, `Activity`, `NetworkUtils`) is kept thin and is
  verified on-device, since it has no protocol logic.

## Known limitations

- The server is designed for **trusted LANs**; there is no TLS and no
  authentication. See [SECURITY.md](../SECURITY.md).
- Only **APIv1** is implemented. A future Unciv release that bumps the auth or
  chat version will require updating `ISALIVE_JSON`.
