# Changelog

All notable changes to **Throid** are documented in this file.

## [1.1.2] - 2026-12-10

- Use the renamed GitHub repository `lvlahti/Throid` for update checks, release notes, About and Help links, and source attribution.
- Preserve the existing application ID, signing compatibility requirements, updater manifest filename, and stored configuration.
- Check that tracked source and documentation do not refer to the obsolete repository slug in CI.

## [1.1.1] - 2026-12-10

- Rebrand the application and APKs to Throid; verify packaged and installed launcher labels.
- Fix the Connections API crash and crash-report restart loop; harden monitoring, reconnection, traffic history and OTP handling.
- Pass unit tests, Android Lint, APK checks and emulator instrumentation.

## [1.1.0] - 2026-12-09

Major **Throne Desktop UI Overhaul, Green Throid Branding, Bypass Iran & Stability Update** (`VERSION_CODE=110`).

### Added — Throne Desktop UI Overhaul (Portrait, Landscape, Tablet & Persian RTL)
- **Desktop Top Bar & 5-Menu Hierarchy** (`DesktopMenuController`, `layout_main.xml`, `layout-land/layout_main.xml`, `layout-sw600dp/layout_main.xml`): Replaced the Material FAB + hidden-drawer primary navigation with Throne Desktop's recognizable **Program**, **Settings**, **Groups**, **Routing**, and **Tools** dropdown menus alongside a compact square mode-ring **Start/Stop** button (`DesktopStartStopButton`).
- **Compact Desktop Controls**: Direct top-bar toggles for **Tun mode**, **Local proxy**, **1-tap Bypass Iran**, **Routing profile picker**, **WARP**, and **AdBlock**.
- **Responsive Multi-Column Server Table** (`ServerTableConfig`, `ProfileRowHolder`, `layout_profile.xml`, `layout_profile_compact.xml`, `layout_profile_list.xml`): Synchronized horizontal scrolling, sticky clickable sortable column headers (`Type`, `Name`, `Address`, `Port`, `Latency`, `Exit IP`, `Speed`, `Traffic`, `Status`), configurable column visibility & compact row density, inline Funnel filter bar, alternating row shading, active `✓` row highlight, pinned row tint, multi-select, long-press context menu, and expandable inline row detail drawer.
- **Integrated Collapsible & Resizable Monitoring Panel** (`DesktopMonitoringPanel`, `layout_monitoring_panel.xml`, `LiveSpeedChartView`, `TimeSeriesChartView`): Docked lower diagnostic workstation with drag splitter handle and instant tabs for **Logs**, **Connections**, **Traffic Graph**, **Runtime Stats**, and **Traffic History** — usable without leaving the server table.
- **Desktop Settings Workstation** (`SettingsFragment`, `layout_settings_desktop.xml`, `layout-sw600dp/layout_settings_desktop.xml`, `layout_preference_category.xml`): Reorganized all settings to mirror Throne Desktop's 5 dialogs (**Basic Settings**, **Routing Settings**, **Tun Settings**, **Preset Settings**, **Integration**) with sub-tabs, Qt `QGroupBox`-style category headers, and a tablet two-pane rail.
- **Desktop Status Bar** (`layout_desktop_statusbar.xml`): Shows running profile, inbound `host:port`, live Proxy/Direct upload & download speeds, and tap-to-ping.
- **Full Persian (`fa`) RTL localization** for all desktop menus, columns, controls, monitoring tabs, and settings labels.

### Added — Official Routing Presets & One-Tap Bypass Iran
- **Zero-Setup Official Routing Presets** (`OfficialRoutePresets`): Built-in offline support for all 8 official `throneproj/routeprofiles` presets — **Default**, **Bypass Iran**, **Bypass China**, **Bypass Russia**, **Proxy China Blocked**, **Proxy Russia Blocked**, **Proxy Antizapret**, and **Proxy Refilter** — preserving exact upstream rule-sets and rule order (`hijack-dns`, `ip_is_private -> direct`, `geoip-ir` / `geosite-ir -> direct`).
- **Prominent 1-Tap Bypass Iran Control**: Directly on the main top bar and in the Routing menu with clear active visual state; activates immediately without manual download or setup.
- **Raw Desktop Routing Validation & Zero Silent Fallback** (`RawRouteValidator`, `ConfigGenerator.buildRawRouteSection`, `RouteManager`): Compatible Throne Desktop raw JSON routing profiles now compile and execute directly on Android sing-box; profiles using desktop-only fields (`process_path`, `tls_spoof`, `preferred_by`, local rule-sets) fail explicitly with clear diagnostics and require explicit user confirmation before switching to Default.

### Changed — Green Throid logo

- Updated the launcher, adaptive, round, themed, splash, About, TV, notification, and Quick Settings artwork. The README uses the same green crown.

### Fixed — Android VPN consent and service startup

- Connect opens the Android VPN consent screen from the active app. Denial leaves Tun mode selected and a subsequent tap can request consent again.
- Service startup failures and device restrictions now have distinct messages. Cold core binding uses the resumed activity and preserves coroutine cancellation.
- VPN profiles using a bare Direct outbound start with a valid DNS configuration.
- The monitoring panel reserves room for profile rows in short landscape windows. The table applies display cutout insets to the shared header and row viewport, removes legacy 80dp FAB bottom padding so scrolled-to-bottom landscape lists remain readable, and avoids double-applying bottom navigation bar insets inside `MainActivity`.

### Fixed — Security, Reliability & Real Time-Series History
- **Android Keystore AES-256-GCM Encrypted OTP Storage** (`OtpStore`): Migrated OTP secrets from plaintext `renown_otp.json` to hardware-backed Keystore AES-256-GCM (`renown_otp.enc`) with OS `FileChannel.lock()` cross-process safety and automatic verified migration + zero-wipe deletion of legacy plaintext files.
- **Power-Aware Background Tunnel Health Monitor** (`TunnelHealthMonitor`, `BaseService`): Removed the screen-off blind skip; uses adaptive background cadence (3× base interval, 180s–300s), escalating soft `resetNetwork()` → `FULL_RECONNECT` with a sliding-window circuit breaker (max 3 reconnects / 15m), immediate Doze-wake probe trigger, and proper `CoroutineScope` cancellation.
- **Real Persistent Time-Series Traffic History** (`TrafficSampleEntity`, Room DB v24 `MIGRATION_23_24`, `TrafficLooper`, `TrafficHistoryFragment`): Records genuine 5-minute bucketed Proxy/Direct traffic deltas (`traffic_samples`) with 30-day pruning, clearly separating time-series charts (`1H`, `24H`, `7D`, `30D`) from lifetime cumulative counters.
- **Theme & Lifecycle Fixes**: Fixed light-mode background override on `Theme.SagerNet.ThroneQDark` and `Theme.SagerNet.ThroneBlackSoft`; cancelled `ProxyInstance.looperScope` on `close()`; guarded `VpnService.onDestroy()` against clearing a newer service instance.

### Removed — Repository Cleanup
- Removed 12 obsolete legacy UI & branding files (`ServiceButton.kt`, `FabProgressBehavior.kt`, `StatsBar.kt`, `layout_stats_bar_content.xml`, `layout-land/layout_stats_bar_content.xml`, `stats_bar_menu.xml`, `main_drawer_menu.xml`, `fab_focus_ring.xml`, `ic_renown_foreground.xml`, `ic_renown_monochrome.xml`, `ic_throne_tile.xml`, `ic_qu_shadowsocks_foreground.xml`).

### Added — Verification & CI
- Expanded JVM unit/security/routing/table/binding tests to **63 tests** (`CoreServiceBindPolicyTest`, `OfficialRoutePresetsTest`, `OtpStoreEncryptionTest`, `TrafficTimeSeriesTest`, `ServerTableConfigTest`, expanded `TunnelHealthBackoffTest`).
- Added 4 Android 14 KVM emulator instrumentation suites in GitHub Actions (`ci.yml`): `VpnConsentTest` (denial, retry, accept, live VPN tunnel, disconnect, reconnect, pre/post-consent imports), `CoreServiceAndConnectivityTest` (cold CoreService bind, config import, real HTTP CONNECT traffic, Bypass Iran `sing-box` route evaluation, VpnService AIDL), `ServerTableLayoutTest` (12-profile vertical layout, header/cell alignment, compact/normal modes, portrait/landscape bottom scroll, monitoring panel collapse/expand), and `RenownScreenshotTest` (desktop UI, Bypass Iran 1-tap, Keystore OTP, and authentic screenshots).

## [1.0.0] - 2026-12-09

Initial production-ready release of **Throid**, an independent GPL-3.0 Android port of **Throne Desktop** built on the native Android & `ThroneCore` foundation of **Throne for Android** (`031a0ab7`) and **Throne Desktop** (`44e16c06`).

### Added — Independent Identity & Throne Desktop UI/UX
- Independent package identity `com.lvlahti.renown`, original app branding, and dual deep-link support (`renown://` and `throne://`).
- Original Throid royal crown-shield adaptive icon, monochrome themed icon, notification/Quick Settings tile icon, TV banner, and splash screen.
- All 5 authentic Throne Desktop themes (**QDarkStyle Dark Slate** default, **BlackSoft**, **FlatGray**, **LightBlue**, **SoftPink**) alongside system Day/Night, AMOLED overlay, and Monet dynamic color.
- Mode-colored status ring on `ServiceButton` matching Throne Desktop's `StartStopButton` (VPN Crimson, Proxy Blue, Connecting Amber, Idle Royal Gold).
- Home screen Throne Desktop Quick-Control Strip: 1-tap VPN/Proxy mode toggle, Routing Profile switcher, Exit-Through (Direct/WARP) chip, AdBlock toggle, searchable Quick Group Switcher (solving upstream #191), and Command Palette trigger.

### Added — Throne Desktop Feature Parity
- **Native Active Connections Viewer** (`ConnectionsFragment` + `CoreApiClient`) querying the local loopback sing-box/Clash API with real-time filtering, numeric IPv4/IPv6 sorting (fixing Desktop #2240), connection inspection, and close/close-all actions.
- **Native Runtime Stats Screen** (`RuntimeStatsFragment`) displaying live profile/group/mode/uptime, routing/WARP exit state, Proxy & Direct speeds, Core CPU & RAM, active connection count, DB size, and protection status.
- **Traffic History Statistics** (`TrafficHistoryFragment`) supporting per-profile and per-group traffic totals (Desktop #2221), proportional usage bars, quick stats enable/disable switch (Android #189), and counter reset.
- **Built-in OTP Manager** (`OtpManagerFragment`, `TotpGenerator`, `OtpStore`) implementing RFC 6238 TOTP & RFC 4226 HOTP, `otpauth://` URI import, 1-tap copy, and automatic `{{otp:Name}}` placeholder expansion in OpenVPN/OpenConnect MFA prompts (`VpnAuthRuntime`).
- **Command Palette** (`CommandPaletteDialog`) providing instant multi-token fuzzy search across profiles, groups, quick actions, and navigation screens.
- **Automatic VPN Tunnel Health Monitor** (`TunnelHealthMonitor`) implementing upstream Android #184 with screen-on gating and bounded exponential backoff recovery.
- Universal APK generation alongside `arm64-v8a`, `armeabi-v7a`, and `x86_64` ABI-split APKs.

### Fixed — Security, Reliability & Upstream Bugs
- **Huawei / Android 15 FGS crash (PR #195 / #187)**: Changed `CoreService` foreground service type from `dataSync` to `specialUse` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE=core`.
- **Xray Custom Full Config `"throne-bridge"` hijack (Issue #194)**: Prevented `Custom.routeXrayListenerRulesViaBridge` from injecting `"throne-bridge"` into unconditional direct-only listener rules when proxy/balancer rules exist.
- **Cloud Backup Secret Exposure**: Set `android:allowBackup="false"` and excluded `sager_net.db` from `backup_rules.xml` and `backup_descriptor.xml`.
- **Plaintext Config Secret Logging**: Redacted generated sing-box and Xray configs via `LogRedactor` before writing debug logs in `ProxyInstance`.
- **Cleartext Traffic Scoping**: Hardened `network_security_config.xml` to disallow cleartext by default outside loopback (`127.0.0.1`, `localhost`) and `ip-api.com`.
- **YAML Nesting Depth DoS (CVE-2022-25857)**: Enforced `MAX_NESTING_DEPTH = 64` and alias cap in `ClashYaml`.
- **Component Validation**: Hardened `BootReceiver` action checks and `QuickToggleShortcut` profile ID validation.
- **Memory & Resource Leaks**: Fixed `MessageStore` static `Snackbar` Activity leak, added `ProxyService.onDestroy()` binder cleanup, and closed subprocess streams in `LogcatFragment` log clear.
- **Service Lifecycle Races**: Fixed premature `DataStore.baseService`/`vpnService` nulling in `BaseService.stopRunner()`, added `closed` check in `ServiceNotification.show()`, implemented `BaseService.persistStats()` via `TrafficLooper.flushToDatabase()`, reduced blocking sleep stall in `NativeInterface.checkDefaultInterfaceUpdate()`, fixed Room query executor to use `Dispatchers.IO`, and fixed `MainActivity.changeState()` passing overwritten `previousState` to `ServiceButton`.

### Added — Tests, CI/CD & Documentation
- Comprehensive unit, security, and regression test suites (`TotpGeneratorTest`, `IpAddressComparatorTest`, `CoreApiClientTest`, `TunnelHealthBackoffTest`, `SecurityAndRegressionTest`, `CommandPaletteFilterTest`).
- GitHub Actions CI (`ci.yml`) and tag-triggered Release (`release.yml`) workflows building `ThroneCore.aar` from pinned upstream source, running unit tests & lint, and generating SHA-256 checksums.
- Complete documentation suite under `docs/` plus `SECURITY.md`, `CONTRIBUTING.md`, and `THIRD_PARTY_NOTICES.md`.
