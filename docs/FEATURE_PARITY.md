# Throne Desktop vs. Throid Feature-Parity Matrix

**Primary Reference:** `throneproj/Throne` @ `44e16c06269013bc780b902979735795cd0ad812`  
**Secondary Reference:** `throneproj/ThroneForAndroid` @ `031a0ab7e834eb7388cf741d4f8779ca9c5b556c`

Status legend:
- **Implemented**: Functional native Android implementation backed by real core/DB/API state.
- **Adapted**: Android-native equivalent of a desktop/Windows-specific capability.
- **Partial**: Functional subset with documented technical limitations.
- **Not Applicable**: Inherently desktop/Windows-only capability that Android's security model does not permit.

---

## 1. Proxy Protocols & Core Capabilities

| Feature | Throne Desktop | ThroneForAndroid | Throid Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| SOCKS4/4a/5 & HTTP/HTTPS | Qt editors + sing-box | `SocksSettingsActivity`, `HttpSettingsActivity` | Preserved + verified | Implemented | Unit/Compile | None |
| Shadowsocks (SIP003, UoT) | `edit_shadowsocks.ui` | `ShadowsocksSettingsActivity` | Preserved | Implemented | Unit/Compile | External SIP003 binaries not bundled |
| VMess / VLESS (sing-box) / Trojan | Qt editors + sing-box | Native Activities + `OutboundFactory` | Preserved | Implemented | Unit/Compile | None |
| Xray VLESS (XHTTP, XDRIVE, mKCP, REALITY, ML-DSA-65, Finalmask) | `edit_xrayvless.ui` + in-process Xray | `XrayVlessSettingsActivity` + in-process Xray in `ThroneCore.aar` | Preserved + Issue #194 fix | Implemented | Unit + Regression | None |
| Hysteria 1/2 (Realm/Port Hopping, Salamander) | `edit_hysteria.ui`, `edit_hysteria_realm.ui` | `HysteriaSettingsActivity` | Preserved | Implemented | Unit/Compile | None |
| TUIC / AnyTLS / Mieru / Snell / ShadowTLS / TrustTunnel | Individual Qt editors | Dedicated SettingsActivities + `ThroneCore.aar` | Preserved | Implemented | Unit/Compile | None |
| NaïveProxy (HTTPS/QUIC via Cronet) | `edit_naive.ui` + `cronet-go` | `NaiveSettingsActivity` + `with_naive_outbound` | Preserved | Implemented | Compile | Built for arm64/arm/x86_64 |
| WireGuard & AmneziaWG (+ QUIC sig gen) | `edit_wireguard*.ui` + `GenQuicSignature` | `WireGuardSettingsActivity` + `QuicSignature` | Preserved | Implemented | Compile | None |
| Cloudflare WARP (MASQUE / WG / AWG + Register) | `edit_masque.ui` + `WarpRegister` | `MasqueSettingsActivity` + `WarpRegistration` | Preserved + Home Exit chip | Implemented | Compile | None |
| OpenVPN & OpenConnect (+ interactive MFA) | `edit_open*.ui` + `dialog_vpn_auth.ui` | `OpenVpn/OpenConnectSettingsActivity` + `VpnAuthActivity` | Enhanced with `{{otp:Name}}` expansion | Implemented | Unit (OTP) / Compile | Auxiliary routing VPN endpoints not supported on Android |
| SSH | `edit_ssh.ui` | `SSHSettingsActivity` | Preserved | Implemented | Compile | None |
| DNS Tunnels (DNSTT/VayDNS/Slipnet, MasterDNS/StormDNS) | `edit_dnstt.ui`, `edit_masterdns.ui` | `DnsttSettingsActivity`, `MasterDnsSettingsActivity` | Preserved | Implemented | Unit/Compile | None |
| Proxy Chaining & Group Front/Landing Proxy | `edit_chain.ui`, `dialog_edit_group.ui` | `ChainSettingsActivity`, `GroupSettingsActivity`, `ChainStepRunner` | Preserved | Implemented | Unit/Compile | None |
| Auto Selector (Failover / Load Balance) | `edit_autoselector.ui`, `dialog_auto_selector.h` | `AutoSelectorSettingsActivity`, `AutoSelectorStatusActivity` | Preserved | Implemented | Unit/Compile | None |
| Custom Outbound / Full Config (sing-box & Xray + Schema) | `edit_custom.ui`, `JsonEditorDialog` | `CustomSettingsActivity`, `JsonEditorActivity` (Rosemoe + `sing-box.json`) | Preserved + #194 fix | Implemented | Unit + Regression | None |
| TLS / uTLS / REALITY / ECH / Fragment / Tricks / Spoof / Mux / Brutal | `TLS.h`, `multiplex.h`, `dialog_preset_settings.ui` | Presets + per-profile editors | Preserved | Implemented | Compile | Raw-socket TLS Spoof restricted by Android permissions |
| Tailscale Endpoint | `edit_tailscale.ui` | Explicitly unsupported | Documented unsupported | Not Applicable | N/A | Android VpnService single-TUN architecture |
| Extra Core (External arbitrary binaries) | `edit_extra_core.ui` | Explicitly unsupported | Documented unsupported | Not Applicable | N/A | Android W^X (`targetSdk 29+`) blocks executing untrusted binaries from app data |

---

## 2. Profile, Group & Subscription Management

| Feature | Throne Desktop | ThroneForAndroid | Throid Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| CRUD, Clone, Pin, Move, Reorder, Multi-select | `ProfilesTableView` + context menu | `ConfigurationFragment` + long-press/selection | Preserved + Command Palette | Implemented | Compile | None |
| Group Tabs & Management | Movable `QTabWidget` | `ViewPager2` + `TabLayout` | Added searchable **Quick Group Switcher** (#191) | Implemented | Compile | None |
| Subscription Info Card (quota, expiry, announcement) | `SubscriptionInfoCard.cpp` | `SubscriptionInfoCard.kt` | Preserved | Implemented | Compile | None |
| Auto/Manual Sub Updates, Filters, Dedup, Cleanup | `SubscriptionFilter.cpp`, `SubscriptionReconcile.cpp` | `SubscriptionUpdater`, `GroupActions` | Preserved | Implemented | Unit/Compile | None |
| Import Clipboard / File / ZIP / Clash YAML / Base64 / `.ovpn` / `.conf` | `ImportService` | `ProfileImport`, `SubscribeFlows` | Hardened `ClashYaml` depth cap + `renown://` | Implemented | Unit + Security | None |
| QR Code Scan & Share | `quirc` screen scan + `qrcodegen` | `ScannerActivity` (camera/gallery) + `QRCodeDialog` | Preserved | Implemented | Compile | None |
| Deep Links (`throne://`, `clash://`) | OS URL scheme handler | `MainActivity` intent filters | Added `renown://` + full `throne://` parity | Implemented | Unit | None |

---

## 3. Testing, Diagnostics & Scanners

| Feature | Throne Desktop | ThroneForAndroid | Throid Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| URL Latency Test (single / group / active) | `TestRunner` | `UrlTestRunner`, `TestPanelController` | Preserved + Runtime Stats test button | Implemented | Unit/Compile | None |
| Speed Test (DL+UL, DL, UL, Simple URL) | `speedtest-go` | `SpeedTestRunner` | Preserved | Implemented | Compile | None |
| Exit IP & Country Lookup (7 providers) | `ExitIp` | `IpTestRunner`, `ExitIp` | Preserved | Implemented | Compile | None |
| Service Reachability Check (AI, Streaming, Social, IP Rep) | `ServiceChecks` (`checks.json`) | `ServiceTestRunner`, `ServiceCheckDialog` | Preserved | Implemented | Compile | None |
| Compound Pipeline Test (URL → Filter → Services → Speed) | `dialog_compound_test.cpp` | `CompoundTestDialog` | Preserved | Implemented | Compile | None |
| WARP Endpoint Finder & DNS Resolver Scanner | `dialog_warp_finder.cpp`, `dialog_scan_instance.ui` | `WarpFinderActivity`, `ResolverScanActivity`, `IpListsActivity` | Preserved | Implemented | Compile | None |
| Core pprof Diagnostics ZIP Export | `DiagnosticsTab.ui` | `DiagnosticsFragment`, `CoreDiagnostics` | Preserved | Implemented | Compile | None |

---

## 4. Networking, Routing, DNS & VPN

| Feature | Throne Desktop | ThroneForAndroid | Throid Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| System VPN / TUN Mode | Wintun / sing-tun (`dialog_vpn_settings.ui`) | `VpnService` (`TunOptions`) | Preserved + Home Mode chip + Lockdown indicator | Implemented | Compile / Device unverified | See `docs/TESTING.md` |
| Local Proxy Mode (Mixed SOCKS/HTTP, Auth, LAN) | System Proxy + Mixed inbound | `ProxyService` + Inbound settings | Preserved + Home Mode chip | Implemented | Compile | Android lacks global system-proxy API; per-app/Wi-Fi proxy used |
| Per-App Proxy & Split Tunneling | Process name/path rules | `AppManagerActivity` (include/exclude) + `package_name` rules | Preserved | Implemented | Compile | None |
| Multi-Profile Routing + Rule-Sets + AdBlock + Remote Routes + Official Presets | `dialog_manage_routes.ui` + `routeprofiles` | `RouteFragment`, `RouteProfileActivity`, `RemoteRouteUpdater` | Added zero-setup `OfficialRoutePresets` (all 8 presets + 1-tap **Bypass Iran**), `RawRouteValidator` direct execution & explicit validation (zero silent fallback) | Implemented | Unit + Emulator UI | Desktop-only raw fields (`process_path`, `tls_spoof`, `preferred_by`) explicitly rejected with dialog |
| Route Lookup / Rule Tester | `dialog_rule_tester.cpp` | `RouteTesterActivity` | Accessible from Desktop Routing Menu & Command Palette | Implemented | Compile | None |
| DNS (Remote, Direct, FakeIP, DoH/DoT/DoQ, Cache, Hosts, Per-Route DNS) | `RouteDnsEditor.cpp` | `DnsSettingsScreens.kt` | Reorganized under Desktop **Routing Settings → DNS** | Implemented | Compile | None |
| Kill Switch / Firewall Guard | Windows WFP / Linux nftables / macOS pfctl | Always-On VPN link | Adapted to Android Always-On + Lockdown VPN detection & UI guidance | Adapted | Compile | Android forbids non-root iptables/WFP; system Lockdown VPN is the sanctioned API |
| Automatic VPN Tunnel Health Monitor | Passive failover via AutoSelector | Not implemented (#184) | Implemented `TunnelHealthMonitor` with screen-off adaptive cadence (180s–300s), escalating soft→full recovery & circuit breaker | Implemented | Unit | Physical device soak test manual |
| Network Transitions, Doze, Boot, Always-On, QS Tile, Widgets | OS service / tray | `DefaultNetworkListener`, `BootReceiver`, `TileService`, Widgets | Hardened lifecycle + `specialUse` FGS (#195) + Doze wake probe | Implemented | Compile | Physical hardware test manual |

---

## 5. Monitoring, Tools & UI/UX

| Feature | Throne Desktop | ThroneForAndroid | Throid v1.1.0 Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| 5-Menu Top Bar (`Program`, `Settings`, `Groups`, `Routing`, `Tools`) | `mainwindow_menus.cpp` | Navigation drawer only | Native compact 5-menu bar (`DesktopMenuController`) in portrait, landscape, and tablet layouts | Implemented | Emulator UI | None |
| Server Table (`ProfilesTableView`) | Multi-column sortable table | Material card list | Synchronized horizontal-scrolling multi-column server table (`Type`, `Name`, `Address`, `Port`, `Latency`, `Exit IP`, `Speed`, `Traffic`, `Status`), sortable headers, column configurator, compact mode, Funnel filter, expandable rows | Implemented | Unit + Emulator UI | None |
| Desktop Settings Hierarchy (`Basic`, `Routing`, `Tun`, `Presets`, `Integration`) | 5 Qt settings dialogs | Nested Android PreferenceFragments | Desktop tabbed Settings workstation (`SettingsFragment`) + Qt `QGroupBox` headers + tablet two-pane rail | Implemented | Emulator UI | None |
| Throne Desktop Themes (QDarkStyle, BlackSoft, FlatGray, LightBlue, SoftPink) | `ThemeManager.cpp` | Only Material colors + Monet | All 5 Desktop themes (**QDarkStyle default**) + fixed Day-mode dark window background override | Implemented | Emulator UI | None |
| Square Mode-Ring `StartStopButton` | `StartStopButton.cpp` | Generic Material FAB | Compact top-bar `DesktopStartStopButton` with mode ring (VPN Crimson / Proxy Blue / Amber / Muted); FAB removed | Implemented | Emulator UI | None |
| Integrated Lower Monitoring Panel | 4-tab dock splitter | Separate drawer screens only | Collapsible & drag-resizable **`DesktopMonitoringPanel`** (`Logs`, `Connections`, `Traffic Graph`, `Runtime Stats`, `Traffic History`) | Implemented | Emulator UI | Connections tab requires Core API enabled |
| Active Connections View | Native `ConnectionsTreeModel` | WebView-only `DashboardFragment` | Integrated tab + full **`ConnectionsFragment`** with numeric IP sort (#2240) + WebView dashboard retained | Implemented | Unit + Compile | Requires Core API enabled |
| Runtime Stats Panel | `RuntimeStatsWidget.ui` | Not present | Integrated tab + full **`RuntimeStatsFragment`** (live CPU/RAM/conns/speeds/uptime/DB) | Implemented | Compile | None |
| Traffic Statistics & Time-Series History | `dialog_traffic_stats.ui` | Per-row counters only | Real 5-minute Room v24 `traffic_samples` time-series (`1H`/`24H`/`7D`/`30D`) + cumulative profile/group totals (#2221, #189) | Implemented | Unit + Emulator UI | 30-day rolling sample retention |
| Live Traffic Graph | `LiveChart.cpp` | `LiveGraphsFragment` | Integrated `LiveSpeedChartView` + full `LiveGraphsFragment` | Implemented | Compile | None |
| Logs (Live tail, Highlight, Regex/Case Search, Redacted Export) | `LogHighlighter` + filter bar | `LogcatFragment`, `LogRedactor` | Integrated filterable logs tab + full `LogcatFragment` + debug config redaction | Implemented | Unit + Emulator UI | None |
| Built-in OTP Manager (TOTP/HOTP + `{{otp:}}`) | `dialog_otp_manager.ui`, `OtpPlaceholder.cpp` | Not implemented | **`OtpManagerFragment`**, `TotpGenerator`, **Keystore AES-256-GCM encrypted `OtpStore`**, `VpnAuthRuntime` expansion | Implemented | Unit + Emulator Keystore | None |
| Command Palette | `CommandPalette.cpp` | Not implemented | **`CommandPaletteDialog`** | Implemented | Unit + Compile | None |
| Backup & Restore (`.thrbackup` v2 + WebDAV) | `BackupArchive.cpp`, `WebDavBackup.cpp` | `BackupFragment`, `WebDAVSettingsActivity` | Integrated under **Settings → Integration → Backup** + disabled insecure Android cloud backup | Implemented | Unit | None |
| Global Hotkeys & System Tray Popup | Desktop OS hotkeys / tray | Not applicable | Replaced with Quick Settings Tile (`ic_renown_tile`), App Shortcuts, Home Widgets, Notification Actions | Adapted | Compile | OS-specific |
