# Mind Wiki

Mind is a lean, local-first desktop database client built with Rust, GTK4, and GtkSourceView 5.

It currently supports **SQLite** and **PostgreSQL**, keeping workspace tabs, query history, and connection metadata locally on disk while storing server passwords in your system keyring.

## Quick installation

The easiest way to get Mind is to download a prebuilt package from [GitHub Releases](https://github.com/SamsterZero/Mind/releases).

| Platform | Available packages | Architectures |
|---|---|---|
| Linux | Flatpak, RPM, Snap, DEB | `x86_64`, `aarch64` |
| Windows | Portable ZIP | x64, ARM64 |

1. Open the [latest release](https://github.com/SamsterZero/Mind/releases/latest).
2. Download the package matching your operating system and architecture.
3. Install the Linux package using your distribution's package manager or open the Flatpak/Snap package with the appropriate software manager.
4. On Windows, extract the ZIP archive and launch the Mind executable.

For detailed setup instructions and troubleshooting, see [Getting Started](Getting-Started).

## Start here

- **New user:** [Getting Started](Getting-Started) and [Connections and Security](Connections-and-Security)
- **SQL workflow:** [SQL Editor and Shortcuts](SQL-Editor-and-Shortcuts)
- **Visual schemas:** [Schema Explorer and ERD](Schema-Explorer-and-ERD)
- **Data & ops:** [Data Browser and Maintenance](Data-Browser-and-Maintenance)
- **Having trouble:** [Troubleshooting](Troubleshooting)

## Current status

Mind currently supports **Linux** and **Windows**:

- **Linux:** Native support for Wayland and X11, with Flatpak, RPM, Snap, and DEB packages for `x86_64` and `aarch64`.
- **Windows:** Portable builds for x64 and ARM64.

SQLite and PostgreSQL are the currently supported database engines.

Additional engines, including **MySQL, MariaDB, DuckDB, MongoDB, and Redis**, are planned. They may appear as upcoming options in the `Connect` dialog as development progresses.

## Downloads

Prebuilt releases are available from the [GitHub Releases](https://github.com/SamsterZero/Mind/releases) page.

Choose the package matching your operating system and architecture.

## Canonical documentation

This Wiki is the readable, user-facing edition of Mind's documentation. The versioned engineering specification in the repository's [`docs/` directory](https://github.com/SamsterZero/Mind/tree/main/docs) is canonical and updated via pull requests.