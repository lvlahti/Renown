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

### 2. Independent Renown Branding

- **Crest**: Minimal geometric crown integrated with a sovereign shield & central signal diamond in burnished royal gold (`#F4D77B` → `#D4AF37` → `#A88222`) set against a deep midnight royal slate vignette (`#1E2D3D` → `#0D141C`).
- **Assets**: Adaptive vector icon (`ic_renown_foreground`, `ic_renown_background`), Android 13+ themed monochrome icon (`ic_renown_monochrome`), monochrome status bar / Quick Settings tile icon (`ic_throne_tile`), branded splash screen (`launch_screen_renown`), legacy density PNGs (`mdpi`–`xxxhdpi`), and Android TV banner (`tv_banner.png`).

### 3. Desktop-to-Mobile Interaction Mapping

| Throne Desktop Pattern | Renown Mobile Adaptation |
| --- | --- |
| 5-button Top Menu Bar (`Program`, `Settings`, `Groups`, `Routing`, `Tools`) | Compact AppBar + Navigation Drawer + horizontal **Home Quick-Control Strip** (`VPN/Proxy`, `Routing Profile`, `Direct/WARP`, `AdBlock`, `Switch Group`, `Command Palette`) |
| Animated `StartStopButton` with mode ring | `ServiceButton` with mode-colored outer ring (**VPN Crimson `#9C1A1A`**, **Proxy Blue `#379BFF`**, **Connecting Amber `#FFB32C`**, **Idle Royal Gold `#D4AF37`**) |
| Movable `QTabWidget` group tabs | `TabLayout` + `ViewPager2` + searchable **Quick Group Switcher** dialog (for users with many groups, solving #191) |
| 7-column `ProfilesTableView` + right-click menu | Touch-friendly single-column (portrait) / multi-column (landscape/tablet) compact cards showing Protocol, Address, Name, color-coded Latency, Exit IP + Country + Service badges, Speed, Traffic, Pinned rows, Running highlight + long-press contextual menu & multi-select |
| 4-tab Lower Panel (`Logs`, `Connections`, `Traffic Graph`, `Runtime Stats`) | Dedicated native mobile screens (`Logs`, `Connections`, `Live Graphs`, `Runtime Stats`, `Traffic History`) accessible via Navigation Drawer, Command Palette, and Bottom Status Bar long-press menu |
| `CommandPalette` (`Ctrl+K`) | Searchable **Command Palette** dialog accessible in 1 tap from the Home Quick-Control Strip |
| Bottom Status Bar (`Running`, `Inbound`, `Proxy/Direct Speed`) | `StatsBar` anchored with `ServiceButton` displaying real-time Proxy UL/DL speeds, Exit Country, connection status, tap-to-ping, and long-press diagnostics menu |
| System Tray & Global Hotkeys | Android Quick Settings Tile, Home Screen Toggle & Status Widgets, dynamic App Shortcuts, customizable Notification action buttons |

### 4. Accessibility, Ergonomics & Platform Polish

- Edge-to-edge system inset handling via `applyListInsets()` / `applyInsetPadding()` across all screens.
- Portrait, landscape (with automatic side-by-side Test Panel on `>=600dp` wide windows), tablet, and Android TV D-pad support.
- Full RTL layout mirroring (`android:supportsRtl="true"`) supporting Persian (`fa_IR`) and Arabic (`ar_SA`).
- Explicit loading, empty, disconnected, and API-disabled states with actionable guidance on every screen.
