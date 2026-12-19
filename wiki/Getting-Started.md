# Getting Started

## Download and install

Prebuilt releases are available on the [GitHub Releases](https://github.com/SamsterZero/Mind/releases) page.

| Platform | Available packages |
|---|---|
| Linux | Flatpak, RPM, Snap, DEB (`x86_64` and `aarch64`) |
| Windows | Portable ZIP (`x64` and ARM64) |

1. Download the package matching your operating system and architecture.
2. On Linux, install the package using the appropriate package manager or software installer.
3. On Windows, extract the ZIP archive and launch the Mind executable.

## Build from source

### System prerequisites

Mind uses Rust (2024 edition) with GTK4 (`v4_22` crate bindings) and GtkSourceView 5. On Debian or Ubuntu, install the required native development packages:

```sh
sudo apt-get update
sudo apt-get install build-essential pkg-config libgtk-4-dev libgtksourceview-5-dev libglib2.0-dev libssl-dev
```

### Build and run

```sh
git clone https://github.com/SamsterZero/Mind.git
cd Mind
cargo run
```

## First steps

1. Press `Ctrl+K` (or open **File → Connect**) to connect to a **SQLite** database (`Browse…` or `Create new…`) or a **PostgreSQL** server.
2. Press `Ctrl+O` (or open **File → Open**) anytime to search and reopen recent SQLite files or saved PostgreSQL connections.
3. Use the **Schema Explorer** on the left to inspect tables, views, indexes, triggers, and types.
4. Open the **View** menu to toggle panels and adjust UI/editor zoom (`70%`–`200%`).
5. Open **Settings → Appearance** (`Ctrl+,`) to switch between **System**, **Light**, and **Dark** modes, paired SQL scheme presets, or custom `.toml` themes.