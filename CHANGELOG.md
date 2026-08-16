# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Android app skeleton: `MainActivity` dashboard, `UncivServerService` foreground
  service, `NetworkUtils` address discovery, notification icon and strings.
- `UncivHttpServer`: Unciv APIv1 file store over NanoHTTPD.
  - `GET /isalive` feature negotiation (`authVersion:0`, `chatVersion:0`).
  - `PUT` / `GET` / `DELETE /files/{name}` with a strict filename whitelist.
  - Atomic writes (tmp + `fsync` + rename) and a 100 MB per-upload cap.
  - Force `Connection: close` on rejected requests to prevent keep-alive
    corruption.
  - `/` index page for browser debugging.
- Gradle-free build pipeline (`build.sh`):
  `aapt2` → `javac` (target 8, `android.jar` bootclasspath) → `d8` →
  `zipalign` → `apksigner`, with a stable debug keystore.
- JVM protocol conformance suite (`test/ProtocolTest.java`) covering feature
  negotiation, byte-exact round trips, 404/400/413 handling, encoded path
  traversal, and concurrent clients.
- Documentation: `docs/protocol.md`, `docs/architecture.md`,
  `docs/hotspot-setup.md`, `CONTRIBUTING.md`, `SECURITY.md`.
- CI workflow (`.github/workflows/ci.yml`) that builds the APK and runs the
  protocol tests on every push.

### Notes
- The project has no runtime dependencies beyond the vendored NanoHTTPD 2.3.1
  (BSD 2-Clause, see `NOTICE`).
