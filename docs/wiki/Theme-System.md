# Theme Management System

Mind provides a centralized, live-applied **Theme Management System** supporting built-in presets, Android 12+ Material You dynamic colors, user-created custom themes, independent Light/Dark variants, a full token editor with live preview, and versioned JSON import/export.

## Built-in Presets

| Preset | Light | Dark | Notes |
|---|---|---|---|
| **Adwaita** | Yes | Yes | Default GNOME-inspired palette |
| **Dynamic (Material You)** | Yes | Yes | Uses `dynamicLightColorScheme` / `dynamicDarkColorScheme` on Android 12+ (`API 31+`), falling back to Adwaita on older devices |
| **Dracula** | Yes | Yes | Classic Dracula Dark + Alucard-inspired Light |
| **Nord** | Yes | Yes | Arctic Polar Night & Snow Storm palettes |
| **Tokyo Night** | No | Yes | Dark-only preset |
| **Catppuccin** | Yes | Yes | Latte (Light) & Mocha (Dark) |
| **GitHub** | Yes | Yes | GitHub Light & Dark Default |
| **Solarized** | Yes | Yes | Solarized Light & Dark |
| **Monokai** | No | Yes | Dark-only preset |

## Variant Resolution & Live Application

`ThemeResolver` resolves the active `ThemeVariant` without ever silently switching presets when a requested Light or Dark variant is absent:

```mermaid
flowchart TD
    A["ThemeSelectionState (selectedPresetId, appearanceMode)"] --> B["ThemeManager.resolveActiveTheme(systemIsDark)"]
    B --> C{"Requested variant exists?"}
    C -- Yes --> D["Use requested Light or Dark variant"]
    C -- No --> E{"Other variant exists in same preset?"}
    E -- Yes --> F["Use other variant of same preset"]
    E -- No --> G["Fallback to Adwaita default"]
    D --> H{"preset.id == 'dynamic' and API >= 31?"}
    F --> H
    H -- Yes --> I["Derive MindExtendedColors from dynamicLight/DarkColorScheme"]
    H -- No --> J["Map ThemeColors -> MindExtendedColors"]
    I --> K["Provide MaterialTheme + LocalMindColors"]
    J --> K
    K --> L["Live update: SqlEditor, Data Browser, ERD, Toolbars, Dialogs"]
```

## Persistence & JSON Import/Export

User selections (`selectedPresetId`, `appearanceMode`) are written via temporary files in `filesDir/theme_prefs.json` using `ATOMIC_MOVE` when supported (with a non-atomic `REPLACE_EXISTING` fallback when `AtomicMoveNotSupportedException` is thrown), while custom themes live as individual versioned JSON files (`schemaVersion = 1`) under `filesDir/themes/` using injective Base64url-encoded filenames (`ThemeRepository`). Built-in presets are immutable and protected from overwrite or deletion. `ThemeRepository` mutations return `Result.failure` on I/O errors (while `ThemeManager` selection persistence keeps the in-memory choice active on transient write failures), and `MainActivity` + `ThemeEditorScreen` preserve the active route, `editingDraft`, `pendingExportPreset`, and editor field/variant edits across activity recreation.

```mermaid
flowchart LR
    UI["Settings / Theme Manager / Theme Editor"] --> VM["ThemeViewModel"]
    VM --> TM["ThemeManager"]
    TM --> Repo["ThemeRepository"]
    Repo --> Prefs["theme_prefs.json (temp + move)"]
    Repo --> Custom["themes/<encoded-id>.json (custom presets)"]
    SAF["Android SAF Document Picker"] <--> VM
    VM <--> Ser["ThemeSerializer (schemaVersion = 1)"]
    Ser --> Val["ThemeValidator (hex, required tokens, schemaVersion)"]
```

## Token Categories

`ThemeColors` (exposed to Compose via `LocalMindColors` as `MindExtendedColors`) models 46 strongly typed color tokens across six categories:

- **Application**: `background`, `surface`, `primary`, `secondary`, `accent`, `onBackground`, `onSurface`, `outline`
- **Navigation & Components**: `toolbar`, `sidebar`, `navigationSelected`, `card`, `dialog`, `button`, `onButton` (applied to filled buttons via `mindFilledButtonColors()`, keeping `primary` for primary-colored content)
- **SQL Editor**: `editorBackground`, `editorForeground`, `cursor`, `selection`, `currentLine`, `lineNumbers`, `keyword`, `string`, `number`, `comment`, `function`, `type`, `operator`, `parameter`, `punctuation`, `errorDiagnostic`, `warningDiagnostic`
- **Data Browser**: `tableHeader`, `tableRow`, `alternateTableRow`, `selectedRow`, `nullValue`
- **ER Diagram**: `entityBackground`, `entityHeader`, `entityBorder`, `relationshipLine`, `relationshipLabel`
- **Feedback**: `success`, `warning`, `error`, `information`
