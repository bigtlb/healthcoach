# Theme files

HealthCoach's built-in themes are defined once in `shared/src/commonMain/composeResources/files/themes/`. Both desktop and Android use these shared packaged resources. The original four palettes preserve the active Kotlin schemes; the additional Mustard, Orange, and Yellow palettes extract the supported light/dark roles from their Material Theme Builder exports. The original four schemes' seed colors and export provenance are not known.

## Built-in catalog

`catalog.json` lists each stable theme ID, display name, preview color, and the paired Material and graph files. IDs `DEFAULT`, `BLUE`, `GREEN`, and `TEAL` match the existing saved settings values; `MUSTARD`, `ORANGE`, and `YELLOW` are additional built-in themes extracted from Material Theme Builder exports. Add a catalog entry and its two JSON files to extend the built-in catalog; the definitions are shared by both platforms.

The `*.material.json` files use the Material Theme Builder export structure at `schemes.light` and `schemes.dark`. Scheme role values are hex colors named with Material role keys such as `primary`, `onPrimary`, `surface`, and `surfaceContainer`. Export metadata and contrast variants are intentionally omitted because HealthCoach only applies the light and dark schemes.

Each paired `*.graph.json` file has `light` and `dark` objects containing `ColorFamily` tokens for graph series and weight changes, plus maintenance/target reference colors and blood-pressure category indicators. Each family uses `color`, `onColor`, `colorContainer`, and `onColorContainer`; all values are `#RRGGBB` hex strings. These colors are independent of Material roles so graph appearance can be tuned separately. Custom colors may reduce contrast or make blood-pressure categories harder to distinguish, so check both light and dark modes when editing them.

## Desktop theme overrides and additions

Desktop can extend the packaged catalog with files in the `themes` directory under the same application data folder used for settings and the database:

- Windows: `%LOCALAPPDATA%\healthcoach\themes\`
- macOS: `~/Library/Application Support/healthcoach/themes/`
- Linux: `$XDG_DATA_HOME/healthcoach/themes/`, or `~/.local/share/healthcoach/themes/` when `XDG_DATA_HOME` is unset

Place files directly in that directory using `name.material.json`; the filename stem supplies the stable ID (uppercased) and display name. For example, `ocean-blue.material.json` is available as `OCEAN-BLUE` and “Ocean Blue”. Reusing a built-in stem such as `default.material.json` overrides that theme on desktop. Android only reads the packaged shared catalog and ignores this desktop directory.

A same-stem `name.graph.json` is optional. When it is absent or has missing tokens, the loader fills those tokens from the packaged `default.graph.json`; missing maintenance and target reference colors are instead derived from that theme's Material `outline` and `primary`. After successfully loading a theme, the desktop loader writes the completed graph sidecar only when it had to supply missing values. Explicit values are retained, and complete graph files are never rewritten. Invalid or unreadable local themes are logged and skipped so the packaged catalog remains available; an absent themes directory or graph sidecar is normal.