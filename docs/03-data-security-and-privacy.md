# Data Security and Privacy

## Local-First Storage & Zero Telemetry

Mind does not collect telemetry, crash analytics, or remote usage logs. Workspace state stays on the local machine. PostgreSQL passwords are excluded from persisted connection profiles and, on Linux, can be stored in the desktop session's D-Bus Secret Service keyring.

```mermaid
flowchart TD
  subgraph Secrets["Sensitive Inputs"]
    Pass["PostgreSQL Passwords"]
    Cert["Optional Root CA PEM Paths"]
    QueryData["User SQL & Result Sets"]
  end

  subgraph Trust["Isolation Boundaries"]
    Keyring["Linux: D-Bus Secret Service (org.freedesktop.secrets)"]
    Tls["PostgreSQL TLS (rustls + native / PEM roots)"]
    Params["Parameterized Queries & Transaction Guards"]
  end

  subgraph Disk["Local Storage (Linux: XDG_DATA_HOME / XDG_CONFIG_HOME)"]
    Db["mind.db — Saved Profiles (No Passwords), History, Tabs"]
    Ini["settings.ini & themes/*.toml — UI Preferences, Themes & Shortcuts"]
  end

  Pass -->|Stored when saved and available| Keyring
  Cert --> Tls
  QueryData --> Params
  Pass -.->|Excluded by serialize_non_secret_config| Db
  Ini -.->|No credentials| Disk

  style Secrets fill:#7f1d1d,stroke:#ef4444,color:#fff
  style Trust fill:#1e3a8a,stroke:#3b82f6,color:#fff
  style Disk fill:#064e3b,stroke:#10b981,color:#fff
```

Storage locations and credential integration depend on the operating system and available desktop services.

---

## Credential & Secret Handling

- **No Plaintext Password Persistence:** `serialize_non_secret_config` in `src/db/connections.rs` explicitly filters out the `password` parameter before persisting connection profiles to `mind.db`.
- **Linux Secret Service Integration:** `src/db/keyring.rs` communicates with `org.freedesktop.secrets` over D-Bus, using a 2-second call timeout. Users can store, inspect or re-prompt for, and forget saved passwords per profile.
- **Session-Only Fallback:** If no D-Bus Secret Service is available in the desktop session, passwords remain in memory for the current application session and are not persisted in the connection profile.

---

## Network Transport Security (PostgreSQL)

`src/db/postgres/tls.rs` configures PostgreSQL TLS using `rustls`, with system-native certificate roots or optional custom PEM root certificates.

The default mode is `verify-full`. When certificate verification is selected, Mind does not silently downgrade to an unverified connection.

| Mode | Encryption | Server Certificate Check | Hostname Check | Notes |
|---|---|---|---|---|
| `prefer` | TLS if supported | Yes when TLS is used | Yes when TLS is used | Attempts TLS, with fallback behavior according to the selected mode |
| `require` | Required | No (unless verified) | No | Encrypts traffic without CA verification |
| `verify-ca` | Required | Yes (system / custom PEM) | No | Validates the certificate chain |
| `verify-full` | Required | Yes (system / custom PEM) | Yes | Default; strictest verification mode |
| `disable` | None | No | No | Displays an explicit unencrypted-connection warning |

Supported certificate configuration includes custom `sslrootcert` PEM paths, system-native roots, and server identity verification using the connection hostname or IP address.

---

## Mutation, Maintenance & File Safety

- **Transaction Protection:** Active uncommitted transactions require user confirmation before disconnecting, switching connections, or exiting. Operations forbidden inside transaction blocks, such as `VACUUM` and `REINDEX CONCURRENTLY`, are guarded.
- **SQLite File & Backup Safety:** Database backups use `rusqlite::backup` and reject overwriting the currently active database file.
- **CSV Import Transactions:** CSV imports use strict RFC 4180 parsing (`src/services/csv_import.rs`) and roll back cleanly inside a transaction if any row violates types or constraints.