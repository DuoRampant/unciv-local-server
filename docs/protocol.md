# Unciv Multiplayer Protocol (APIv1)

This document describes the wire protocol implemented by `UncivHttpServer`.
It is written so that anyone can re-implement a compatible server from scratch,
or reason about this one.

## Background

Unciv's multiplayer is a **file store with a health check**. The game client
serializes a turn's state to JSON, compresses it (gzip), encodes it for
transport (base64), and exchanges it with any plain HTTP server. The server does
not simulate a world, does not relay moves, and does not authenticate players —
it only stores and serves files.

## Feature negotiation

| Endpoint | Method | Response |
| --- | --- | --- |
| `/isalive` | `GET` | `200` + JSON feature set |

Unciv probes the server on startup and when the player presses **Check
connection to server**. The response is a JSON object:

```json
{"authVersion":0,"chatVersion":0}
```

- `authVersion` — if non-zero, clients expect a password-authentication flow.
- `chatVersion` — if non-zero, clients enable the in-game chat panel.

This server intentionally reports `0` for both, which tells the client to run in
plain, password-free mode. The client caches this result and uses it to decide
which UI features to show.

## File endpoints

All save files live under `/files/{fileName}`.

| Method | Path | Success | Failure |
| --- | --- | --- | --- |
| `PUT` | `/files/{name}` | `200` | `400` bad name, `413` too large |
| `GET` | `/files/{name}` | `200` + raw body | `404` |
| `DELETE` | `/files/{name}` | `200` | `404` |

### Naming

Unciv names files after the game UUID, optionally with a `_Preview` suffix:

```
/files/0e4c9a1e-...-7f3a          # full game state
/files/0e4c9a1e-...-7f3a_Preview  # thumbnail used in the load-game list
```

Every name is validated against a strict whitelist:

```
^[A-Za-z0-9._-]{1,128}$
```

This rejects empty names, spaces, slashes, dot-dot traversal, and anything else
that could escape the storage directory. Requests that fail validation receive
`400 Bad Request`; because the body of a rejected `PUT` is never consumed, the
server answers with `Connection: close` so the stale bytes cannot corrupt a
subsequent keep-alive request.

### Body format

The body of a `PUT` (and the payload returned by `GET`) is **gzip + base64**:

```
fileBytes      = gzip(json)                     // binary
transportBytes = base64encode(fileBytes)        // ASCII text
```

Transport bytes are pure ASCII text, which is why a plain-text HTTP body round
trips losslessly. The server treats the payload as opaque bytes — it neither
decompresses nor validates the content. This keeps the server small and robust
to future game-version changes.

### Uploads

- Bodies are read into memory after NanoHTTPD spills large ones to a temp file.
- A per-upload cap of **100 MB** (well beyond any real save) enforces a
  `413 Payload Too Large`.
- Writes are **atomic**: the payload is written to `<name>.tmp`, fsynced, then
  renamed over the target. A crash between the two steps leaves only a temp
  file, never a half-written save.

## HTTP-level details

- **Content-Type**: the server responds with `text/plain` (files) and
  `application/json` (`/isalive`). The Unciv client does not depend on the
  content type of file responses.
- **Cleartext**: the server is plain HTTP. The official Android app ships with
  `android:usesCleartextTraffic="true"`, so `http://` addresses work without
  extra configuration.
- **Redirects**: the client follows redirects, and this server never issues
  them — a single endpoint serves the file directly.
- **Keep-alive**: HTTP/1.1 connections are reused where safe. Any request whose
  body was rejected before being read forces `Connection: close`.

## Concurrency

The server handles each connection on its own thread (NanoHTTPD thread-per-
connection). Concurrent `PUT`/`GET`/`DELETE` on the same file are safe because
writes are atomic and reads open the file after the rename is visible.

## Compatibility

This implementation targets the **APIv1** protocol spoken by current Unciv
releases (auth/chat version `0`). If a future Unciv release bumps
`authVersion` or `chatVersion`, only `ISALIVE_JSON` in `UncivHttpServer.java`
needs updating — the file endpoints have remained stable for years.
