# Changelog

All notable changes to **Renown** are documented in this file.

## [1.0.0] - 2026-12-09

Initial production-ready release of **Renown**, an independent GPL-3.0 Android port of **Throne Desktop** built on the native Android & `ThroneCore` foundation of **Throne for Android** (`031a0ab7`) and **Throne Desktop** (`44e16c06`).

### Added — Independent Identity & Throne Desktop UI/UX
- Independent package identity `com.lvlahti.renown`, app name **Renown**, and dual deep-link support (`renown://` and `throne://`).
- Original Renown royal crown-shield adaptive icon, monochrome themed icon, notification/Quick Settings tile icon, TV banner, and splash screen.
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
