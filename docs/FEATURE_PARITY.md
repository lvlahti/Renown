# Throne Desktop vs. Renown Feature-Parity Matrix

**Primary Reference:** `throneproj/Throne` @ `44e16c06269013bc780b902979735795cd0ad812`  
**Secondary Reference:** `throneproj/ThroneForAndroid` @ `031a0ab7e834eb7388cf741d4f8779ca9c5b556c`

Status legend:
- **Implemented**: Functional native Android implementation backed by real core/DB/API state.
- **Adapted**: Android-native equivalent of a desktop/Windows-specific capability.
- **Partial**: Functional subset with documented technical limitations.
- **Not Applicable**: Inherently desktop/Windows-only capability that Android's security model does not permit.

---

## 1. Proxy Protocols & Core Capabilities

| Feature | Throne Desktop | ThroneForAndroid | Renown Adaptation | Status | Testing | Limitations |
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

| Feature | Throne Desktop | ThroneForAndroid | Renown Adaptation | Status | Testing | Limitations |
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

| Feature | Throne Desktop | ThroneForAndroid | Renown Adaptation | Status | Testing | Limitations |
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

| Feature | Throne Desktop | ThroneForAndroid | Renown Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| System VPN / TUN Mode | Wintun / sing-tun (`dialog_vpn_settings.ui`) | `VpnService` (`TunOptions`) | Preserved + Home Mode chip + Lockdown indicator | Implemented | Compile / Device unverified | See `docs/TESTING.md` |
| Local Proxy Mode (Mixed SOCKS/HTTP, Auth, LAN) | System Proxy + Mixed inbound | `ProxyService` + Inbound settings | Preserved + Home Mode chip | Implemented | Compile | Android lacks global system-proxy API; per-app/Wi-Fi proxy used |
| Per-App Proxy & Split Tunneling | Process name/path rules | `AppManagerActivity` (include/exclude) + `package_name` rules | Preserved | Implemented | Compile | None |
| Multi-Profile Routing + Rule-Sets + AdBlock + Remote Routes | `dialog_manage_routes.ui` | `RouteFragment`, `RouteProfileActivity`, `RemoteRouteUpdater` | Added Home Routing & AdBlock quick chips | Implemented | Unit/Compile | Raw desktop-only JSON routes preserved read-only for backup round-trip |
| Route Lookup / Rule Tester | `dialog_rule_tester.cpp` | `RouteTesterActivity` | Accessible from Routes & Command Palette | Implemented | Compile | None |
| DNS (Remote, Direct, FakeIP, DoH/DoT/DoQ, Cache, Hosts, Per-Route DNS) | `RouteDnsEditor.cpp` | `DnsSettingsScreens.kt` | Preserved | Implemented | Compile | None |
| Kill Switch / Firewall Guard | Windows WFP / Linux nftables / macOS pfctl | Always-On VPN link | Adapted to Android Always-On + Lockdown VPN detection & UI guidance | Adapted | Compile | Android forbids non-root iptables/WFP; system Lockdown VPN is the sanctioned API |
| Automatic VPN Tunnel Health Monitor | Passive failover via AutoSelector | Not implemented (#184) | Implemented `TunnelHealthMonitor` with backoff | Implemented | Unit | Device soak test unverified |
| Network Transitions, Doze, Boot, Always-On, QS Tile, Widgets | OS service / tray | `DefaultNetworkListener`, `BootReceiver`, `TileService`, Widgets | Hardened lifecycle + `specialUse` FGS (#195) | Implemented | Compile | Device test unverified |

---

## 5. Monitoring, Tools & UI/UX

| Feature | Throne Desktop | ThroneForAndroid | Renown Adaptation | Status | Testing | Limitations |
| --- | --- | --- | --- | --- | --- | --- |
| Throne Desktop Themes (QDarkStyle, BlackSoft, FlatGray, LightBlue, SoftPink) | `ThemeManager.cpp` | Only Material colors + Monet | Added all 5 Desktop themes; **QDarkStyle default** | Implemented | Compile | None |
| Animated Mode-Ring `StartStopButton` | `StartStopButton.cpp` | Generic Material FAB | Added mode-colored outer ring (VPN Crimson / Proxy Blue / Amber / Gold) | Implemented | Compile | None |
| Active Connections View | Native `ConnectionsTreeModel` | WebView-only `DashboardFragment` | Added **native `ConnectionsFragment`** + numeric IP sort (#2240) + WebView dashboard retained | Implemented | Unit + Compile | Requires Core API enabled |
| Runtime Stats Panel | `RuntimeStatsWidget.ui` | Not present | Added **native `RuntimeStatsFragment`** (live CPU/RAM/conns/speeds/uptime/DB) | Implemented | Compile | None |
| Traffic Statistics History (Profile + Group) | `dialog_traffic_stats.ui` | Per-row counters only | Added **native `TrafficHistoryFragment`** (by profile & group #2221 + stats toggle #189) | Implemented | Compile | Cumulative totals (no separate hourly DB yet) |
| Live Traffic Graph | `LiveChart.cpp` | `LiveGraphsFragment` | Preserved | Implemented | Compile | None |
| Logs (Live tail, Highlight, Regex/Case Search, Redacted Export) | `LogHighlighter` + filter bar | `LogcatFragment`, `LogRedactor` | Fixed subprocess leak + debug config redaction | Implemented | Unit + Compile | None |
| Built-in OTP Manager (TOTP/HOTP + `{{otp:}}`) | `dialog_otp_manager.ui`, `OtpPlaceholder.cpp` | Not implemented | Implemented **`OtpManagerFragment`**, `TotpGenerator`, `OtpStore`, `VpnAuthRuntime` expansion | Implemented | Unit (RFC 6238) | None |
| Command Palette | `CommandPalette.cpp` | Not implemented | Implemented **`CommandPaletteDialog`** | Implemented | Unit + Compile | None |
| Backup & Restore (`.thrbackup` v2 + WebDAV) | `BackupArchive.cpp`, `WebDavBackup.cpp` | `BackupFragment`, `WebDAVSettingsActivity` | Preserved + disabled insecure Android cloud backup | Implemented | Unit | None |
| Global Hotkeys & System Tray Popup | Desktop OS hotkeys / tray | Not applicable | Replaced with Quick Settings Tile, App Shortcuts, Home Widgets, Notification Actions | Adapted | Compile | OS-specific |
