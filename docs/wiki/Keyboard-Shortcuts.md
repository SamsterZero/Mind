# Keyboard Shortcuts & Editor Actions

Mind supports hardware keyboard shortcuts via `DefaultKeyBindings` as well as touch toolbar actions in `SqlWorkspace`.

## Hardware Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl/Cmd + Z` | Undo |
| `Ctrl/Cmd + Shift + Z` or `Ctrl/Cmd + Y` | Redo |
| `Ctrl/Cmd + A` | Select all |
| `Ctrl/Cmd + F` | Open Find bar |
| `Ctrl/Cmd + H` | Open Find & Replace bar |
| `Ctrl/Cmd + L` | Select current line |
| `Ctrl/Cmd + /` | Toggle `-- ` SQL line comment |
| `Ctrl/Cmd + D` | Duplicate current line |
| `Tab` | Insert indent or indent selected lines |
| `Shift + Tab` | Outdent current or selected lines |

## Smart Typing (`InputTransformation`)

- **Auto-indent:** Pressing `Enter` copies the leading whitespace of the current line.
- **Auto-close pairs:** Typing `(`, `[`, `'`, `"`, or `` ` `` inserts the matching closing delimiter; typing the closing delimiter when already present skips over it; pressing `Backspace` inside an empty pair deletes both characters.
