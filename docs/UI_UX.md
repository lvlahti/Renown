# Renown UI/UX Design & Mobile Adaptation

## Visual Philosophy

Renown brings the immediately recognizable, information-dense, precision aesthetic of **Throne Desktop** to Android without shrinking desktop chrome onto a smartphone screen.

### 1. Authentic Throne Desktop Color Palettes

Renown ships all 5 bundled Throne Desktop themes from `src/ui/setting/ThemeManager.cpp`, making **QDarkStyle Dark Slate** the out-of-the-box default:

| Theme | Primary / Chrome | Elevated Card Surface | Accent / Link | Reference |
| --- | --- | --- | --- | --- |
| **Throne Dark Slate (QDarkStyle)** *(Default)* | `#19232D` | `#22303D` | `#346792` / `#6FC0FF` | `res/darkstyle.qss` |
| **Throne BlackSoft** | `#444444` | `#4E4E4E` | `#5AB0FF` | `res/theme/feiyangqingyun/qss/blacksoft.css` |
| **Throne FlatGray** | `#2A6CB0` | `#F2F6FA` | `#379BFF` | `res/theme/feiyangqingyun/qss/flatgray.css` |
| **Throne LightBlue** | `#1D6FB8` | `#E3F3FF` | `#3299FF` | `res/theme/feiyangqingyun/qss/lightblue.css` |
| **Throne SoftPink** | `#B92BA6` | `#FCE9F8` | `#FB7299` | `res/theme/feiyangqingyun/qss/softpink.css` |

Android 12+ **Monet Dynamic Color**, **AMOLED Pure Black overlay**, **Light/Dark/Auto-Battery**, and all legacy Material swatches remain available in **Settings → Appearance**.

### 2. Official Monochrome Renown Branding

- **Master Artwork**: Preserves the exact supplied circular monochrome troll-and-crown artwork (`branding/renown_logo_master.png`, SHA-256 documented in [BRANDING_AND_LICENSING.md](BRANDING_AND_LICENSING.md)) with zero recoloring, shadows, gradients, or decorative shields.
- **Generated Assets** (`tools/generate_branding_assets.py`): Adaptive launcher foreground (`ic_renown_logo_foreground.png` sized inside the Android adaptive safe zone), pure white adaptive background (`ic_renown_background.xml`), Android 13+ Material You monochrome icon (`ic_renown_logo_monochrome.png`), round & legacy launcher icons (`mdpi`–`xxxhdpi`), monochrome notification & Quick Settings silhouette (`ic_renown_tile.xml`), light/dark splash screens (`launch_screen_renown.xml`), About page logo (`ic_renown_logo_about.png`), TV banner (`tv_banner.png`), and GitHub README artwork (`docs/assets/renown-logo.png`).

### 3. Throne Desktop Structural Recreation on Android

| Throne Desktop Component | Renown v1.1.0 Native Android Implementation |
| --- | --- |
| 5-Menu Top Bar (`Program`, `Settings`, `Groups`, `Routing`, `Tools`) | Compact desktop menu bar (`DesktopMenuController`) in `layout_main.xml` (portrait), `layout-land/layout_main.xml` (single-row Windows ribbon), and `layout-sw600dp/layout_main.xml` (tablet) — no hidden drawer required |
| Square `StartStopButton` with mode ring | Compact top-bar `DesktopStartStopButton` with mode ring (**VPN Crimson**, **Proxy Blue**, **Connecting Amber**, **Idle Muted**) — oversized Material FAB removed |
| Mode & Routing Ribbon (`Tun`, `System Proxy`, `Routing`, `WARP`, `AdBlock`) | Compact rectangular controls for **Tun mode**, **Local proxy**, **1-tap Bypass Iran**, **Official Route Preset Picker**, **WARP**, and **AdBlock** |
| Movable `QTabWidget` group tabs + `ProfilesTableView` | Group tabs + synchronized horizontal-scrolling **Multi-Column Server Table** (`Type`, `Name`, `Address`, `Port`, `Latency`, `Exit IP`, `Speed`, `Traffic`, `Status`) with clickable sortable headers, configurable columns, compact row mode, inline Funnel filter, alternating rows, `✓` active highlight, multi-select, long-press context menu, and expandable inline row details |
| 4-Tab Lower Dock Panel (`Logs`, `Connections`, `Traffic Graph`, `Runtime Stats`) | Collapsible & drag-resizable **`DesktopMonitoringPanel`** directly below the server table with **Logs**, **Connections**, **Traffic Graph**, **Runtime Stats**, and **Traffic History** (real 5-minute Room v24 time-series chart) |
| 5 Settings Dialogs (`Basic`, `Routing`, `Tun`, `Presets`, `Integration`) | Desktop-reorganized **`SettingsFragment`** workstation (`layout_settings_desktop.xml`, tablet two-pane `layout-sw600dp/layout_settings_desktop.xml`) with Qt `QGroupBox` section headers (`layout_preference_category.xml`) |
| Bottom Status Bar (`Running`, `Inbound`, `Proxy/Direct Speed`) | Compact `layout_desktop_statusbar.xml` showing active profile, inbound `host:port`, real-time Proxy/Direct speeds, and tap-to-ping |
| System Tray & Global Hotkeys | Android Quick Settings Tile (`ic_renown_tile`), Home Screen Widgets, dynamic App Shortcuts, Notification actions, and **Command Palette** |

### 4. Accessibility, Ergonomics & Platform Polish

- Dedicated **Portrait**, **Landscape**, and **Tablet (`sw600dp`)** XML layouts — not merely stretched portrait views.
- Edge-to-edge system inset handling across all screens and dialogs.
- Full RTL layout mirroring (`android:supportsRtl="true"`) with complete **Persian (`fa`)** translations for all desktop menus, table columns, controls, monitoring tabs, and settings.
- Explicit validation, loading, empty, disconnected, and error states — never silently falling back on incompatible raw desktop routes.
