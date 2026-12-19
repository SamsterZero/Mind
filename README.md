# Mind

Mind is a lean, local-first desktop database client built with Rust, GTK4, and GtkSourceView 5.

It currently supports **SQLite** and **PostgreSQL** with zero telemetry, local workspace storage, OS keyring secret isolation, and explicit PostgreSQL TLS verification.

**Available platforms:**
- **Linux:** Flatpak, RPM, Snap, and DEB packages (`x86_64` and `aarch64`).
- **Windows:** Portable builds for x64 and ARM64.

**Quick links:** [Releases](https://github.com/SamsterZero/Mind/releases) · [User Wiki](https://github.com/SamsterZero/Mind/wiki) · [Architecture](docs/02-architecture.md) · [Security & Privacy](docs/03-data-security-and-privacy.md) · [Contributing](CONTRIBUTING.md)

![Minimal SQL Client](/docs/screenshots/query-editor-transaction.png)

## What it does

- **SQLite and PostgreSQL connections:** Open recent files or saved profiles with instant search (`Ctrl+O`), or start a new connection (`Ctrl+K`) via dedicated DBMS tabs with Devicon icons.

![Main workspace](/docs/screenshots/main-workspace.png)

- **Dialect-aware SQL editor:** Multi-tab editor with session recovery, custom SQLite and PostgreSQL lexers (including `$$` dollar quotes, `::` casts, and `BEGIN...END` blocks), formatting, diagnostics, schema-aware autocomplete, bind parameters, and Go to Definition (`F12`).
- **Schema Explorer & Interactive ERD:** Browse SQLite tables, views, indexes, and triggers, or PostgreSQL schemas, tables, materialized views, foreign tables, functions, procedures, sequences, and custom enum/domain/composite types alongside a pan/zoom/drag ERD canvas.

![Schema Browser with ERD](/docs/screenshots/schema-browser-erd.png)

- **Data Browser & Mutations:** Inspect tables with pagination, sorting, filtering, inline cell editing, row insert/delete, explicit `NULL` handling, and transaction state controls (`BEGIN` / `COMMIT` / `ROLLBACK`).
- **Export, Import & Maintenance:** Export results to CSV or JSON, import RFC 4180 CSVs, run SQLite online backups, restores, and integrity/foreign-key checks, run PostgreSQL maintenance (`ANALYZE`, `VACUUM`, `REINDEX`, `REFRESH MATERIALIZED VIEW`), and inspect read-only PostgreSQL server statistics.
- **Desktop UX:** Follow System, Light, or Dark Adwaita modes (including live desktop portal color-scheme updates), switch between paired GtkSourceView scheme presets or custom `.toml` themes via **Settings → Appearance** (with live preview, contrast warnings, and import/export), zoom workspace UI and SQL text from the View menu, hide toolbars/panels, and reassign keyboard shortcuts with duplicate detection.

## Downloads

Prebuilt packages are available on the [GitHub Releases](https://github.com/SamsterZero/Mind/releases) page.

| Platform | Package format | Architectures |
|---|---|---|
| Linux | Flatpak | x86_64, aarch64 |
| Linux | RPM | x86_64, aarch64 |
| Linux | Snap | x86_64, aarch64 |
| Linux | DEB | x86_64, aarch64 |
| Windows | Portable ZIP | x64, ARM64 |

Choose the package matching your operating system and architecture. Windows builds are portable and do not require a traditional installer.

## How data and privacy work

Mind runs as a local desktop application without telemetry or cloud sync.

- **Application state:** Connection profiles (excluding passwords), query history, saved queries, and open workspace tabs are stored locally. On Linux, the default database location is `~/.local/share/mind/mind.db`, configurable through `$XDG_DATA_HOME`.
- **Preferences:** On Linux, theme mode, active theme selection, editor settings, zoom level, and custom shortcuts are stored in `~/.config/mind/settings.ini`, configurable through `$XDG_CONFIG_HOME`. User-created themes are stored in `~/.config/mind/themes/`.
- **Secrets:** PostgreSQL passwords are not written into application configuration files or `mind.db`. On Linux, when Secret Service integration is available and enabled, credentials are stored in the system D-Bus Secret Service (`org.freedesktop.secrets`).
- **Transport security:** PostgreSQL connections use `rustls` with configurable SSL modes (`prefer`, `require`, `verify-ca`, `verify-full`, `disable`) and optional PEM Root CA paths.

Storage locations and credential integration are platform-dependent. See [Data Security & Privacy](docs/03-data-security-and-privacy.md) for the full trust model.

## Getting started

### Download a release

Visit the [GitHub Releases](https://github.com/SamsterZero/Mind/releases) page and download the package matching your platform and architecture.

- **Linux:** Install the downloaded Flatpak, RPM, Snap, or DEB package using the appropriate package manager or software installer.
- **Windows:** Extract the portable ZIP archive and launch the Mind executable.

### Build from source

Install Rust plus GTK4 and GtkSourceView 5 development libraries. For example, on Debian/Ubuntu:

```sh
sudo apt-get install build-essential pkg-config libgtk-4-dev libgtksourceview-5-dev libglib2.0-dev libssl-dev
cargo run
```

For full build and user guides, see the [User Wiki](https://github.com/SamsterZero/Mind/wiki) and [CONTRIBUTING.md](CONTRIBUTING.md).

## Documentation

Use the [engineering context](docs/README.md) when working on the codebase or architecture, and the [GitHub Wiki](https://github.com/SamsterZero/Mind/wiki) (source pages mirrored in [`wiki/`](wiki/)) for end-user guides. Setup, lint/test commands, and pull-request rules live in [CONTRIBUTING.md](CONTRIBUTING.md).

## Contributing and security

Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. Report vulnerabilities privately as described in [SECURITY.md](SECURITY.md). Community participation is governed by the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

Mind is licensed under the [MIT License](LICENSE).