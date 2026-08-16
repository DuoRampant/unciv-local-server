# Security Policy

## Scope

This project is a **trusted-LAN multiplayer file store** for Unciv. It is not
designed to be exposed to the internet, and doing so is explicitly discouraged.
The threat model assumes every client is a player you already trust.

Within that model we still take the following seriously:

- **Path traversal** — filenames are whitelisted (`^[A-Za-z0-9._-]{1,128}$`),
  so a request like `GET /files/../secret.txt` is rejected before touching the
  filesystem.
- **Resource exhaustion** — uploads are capped at 100 MB; oversized `PUT`s are
  rejected by declared `Content-Length` without buffering the body.
- **Data corruption** — saves are written atomically (tmp + `fsync` + rename).
- **Keep-alive poisoning** — bodies of rejected requests are never left on a
  reused socket; such responses force `Connection: close`.
- **Over-broad permissions** — the app requests only the permissions it
  actually needs (see [README](README.md#security-considerations)).

## Out of scope (by design)

- **Authentication / authorization** — the server reports `authVersion:0`.
- **Encryption (TLS)** — cleartext HTTP is required by the Unciv client.
- **DoT / DDoS protection** — anything beyond the simple size cap.

If you need those, run an internet-facing Unciv server instead of this app.

## Reporting a vulnerability

Please **do not open a public issue**. Instead email the maintainers (contact
details in the repository settings) or open a private vulnerability report via
GitHub's **Security → Report a vulnerability** feature. Include:

- the Unciv Local Server version and Android version;
- steps to reproduce, including the request if relevant;
- impact assessment.

You will receive a response within 5 business days. We will coordinate a fix,
credit the reporter (with consent), and publish an advisory if warranted.

## Supported versions

| Version | Supported |
| --- | --- |
| `main` (unreleased) | ✅ Active development |
| Tagged releases | ✅ Bug/security fixes |
| Earlier versions | ❌ Upgrade advised |
