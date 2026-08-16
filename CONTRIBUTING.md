# Contributing to Unciv Local Server

Thanks for your interest! This project is intentionally small, dependency-free,
and easy to review. The guidelines below keep it that way.

## Ground rules

- **No new runtime dependencies.** If your change needs a library, we will
  discuss it hard before accepting it. Vendoring is preferred over adding a
  build system.
- **Keep the server JVM-pure.** The HTTP handler must never import `android.*`,
  because it is tested on a plain JVM.
- **Everything in English.** Code, comments, docs, commit messages, and UI
  strings are English.
- **Small, focused PRs.** One logical change per pull request.

## Development workflow

1. Fork the repository and create a branch:
   ```bash
   git checkout -b fix/something
   ```
2. Make your change.
3. Verify it:
   ```bash
   ./scripts/run_protocol_test.sh   # protocol conformance (no device needed)
   ./build.sh                        # full APK build
   ```
   Add a regression test to `test/ProtocolTest.java` for any protocol-level
   change.
4. Commit with a descriptive message:
   ```text
   <verb> <area>: <short summary>

   <optional body explaining the why>
   ```
   Examples: `fix: reject oversized uploads before reading the body`,
   `docs: clarify hotspot isolation troubleshooting`.
5. Open a pull request. Describe what changed and why, and how you verified it.

## Code style

- Java 8 source level, so the code uses classic Java (no lambdas required, no
  module system).
- 4-space indentation, no tabs; braces on the same line; `final` on parameters
  where it aids clarity.
- All Android resources created programmatically in `MainActivity`; new
  resources in `res/` only when unavoidable.
- Log via `java.util.logging` in the server, `android.util.Log` in the app
  shell.

## Reporting issues

Before opening an issue:

- Search the existing issues and the [troubleshooting guide](docs/hotspot-setup.md).
- State your Android version, the Unciv version, and (for connectivity issues)
  the hotspot behavior. Include exact server addresses and error text.

For security vulnerabilities, **do not** open an issue — follow
[SECURITY.md](SECURITY.md).

## License

By contributing you agree that your contributions are licensed under the
[MIT License](LICENSE).
