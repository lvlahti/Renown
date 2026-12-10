<p align="center">
  <img src="docs/assets/throid-logo.png" alt="Throid Logo" width="128" height="128" />
</p>

<h1 align="center">Throid</h1>

<p align="center">
  <strong>Throne Desktop redesigned natively for Android</strong> — powered by <code>ThroneCore</code> (<code>sing-box</code> + <code>Xray-core</code>)
</p>

**Throid** is a full-featured, open-source, native Android VPN and proxy client that recreates the recognizable structure, menus, server table, routing presets, settings hierarchy, and integrated monitoring workstation of **Throne Desktop** (`throneproj/Throne`) on the native Android & `ThroneCore` foundation of **Throne for Android** (`throneproj/ThroneForAndroid`).

> **Independent Derivative Notice:** Throid is an independent GPL-3.0 derivative project maintained at [lvlahti/Throid](https://github.com/lvlahti/Throid). It is **not** an official release of the Throne project. Full attribution and upstream commit references are preserved in [docs/UPSTREAM.md](docs/UPSTREAM.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Logo provenance and third-party artwork/trademark notices are documented in [docs/BRANDING_AND_LICENSING.md](docs/BRANDING_AND_LICENSING.md).

---

## Download

**[Download Throid from GitHub Releases](https://github.com/lvlahti/Throid/releases/latest)** · [Build status and test artifacts](https://github.com/lvlahti/Throid/actions) · [Changelog](CHANGELOG.md)

Choose the APK for your device architecture (arm64-v8a for most modern phones, or universal). Current published APKs are debug builds; an update over an existing installation requires the same signing certificate. Back up your profiles before replacing an incompatible installation.

## Highlights

- **True Throne Desktop UI Overhaul (Portrait, Landscape, Tablet & Persian RTL)**
  - **5-Menu Desktop Top Bar**: Direct touch-friendly dropdown menus for **Program**, **Settings**, **Groups**, **Routing**, and **Tools** alongside a compact square mode-ring **Start/Stop** button — no oversized Material FAB or hidden drawer navigation.
  - **Compact Desktop Controls**: Direct top-bar controls for **Tun mode**, **Local proxy**, **1-tap Bypass Iran**, **Routing profile picker**, **WARP**, and **AdBlock**.
  - **Single-Column Profile List with Aligned Server Columns**: Sticky clickable sortable headers (`Type`, `Name`, `Address`, `Port`, `Latency`, `Exit IP`, `Speed`, `Traffic`, `Status`), synchronized horizontal scrolling, configurable columns & compact rows, inline Funnel filter, alternating row tint, `✓` active row highlight, multi-select, long-press context menu, and expandable inline row details.
  - **Integrated Collapsible & Resizable Monitoring Panel**: Docked below the server table with instant tabs for **Logs**, **Connections**, **Traffic Graph**, **Runtime Stats**, and **Traffic History** (real 5-minute Room v24 time-series charts distinct from lifetime cumulative totals).
  - **Desktop Settings Workstation**: Mirrors Throne Desktop's 5 dialogs (**Basic Settings**, **Routing Settings**, **Tun Settings**, **Preset Settings**, **Integration**) with sub-tabs, Qt `QGroupBox`-style category headers, and a two-pane tablet rail.
  - **5 Authentic Throne Desktop Themes**: **QDarkStyle Dark Slate** (default), **BlackSoft**, **FlatGray**, **LightBlue**, and **SoftPink**, plus AMOLED overlay and Monet dynamic color.
- **Zero-Setup Official Routing Presets & One-Tap Bypass Iran**
  - Built-in offline support for all 8 official `throneproj/routeprofiles` presets (**Bypass Iran**, **Bypass China**, **Bypass Russia**, **Default**, **Proxy China Blocked**, **Proxy Russia Blocked**, **Proxy Antizapret**, **Proxy Refilter**) preserving exact upstream rules (`geoip-ir`, `geosite-ir` → direct).
  - **Raw Desktop Routing Compatibility**: Validated raw JSON routing profiles from Throne Desktop execute directly on Android; desktop-only fields fail explicitly with diagnostics and require user confirmation rather than silently falling back to direct traffic.
- **Complete Protocol & Core Support (`ThroneCore` — `sing-box` + `Xray-core`)**
  - 26 protocol & outbound types: VLESS (sing-box & Xray XHTTP/XDRIVE/mKCP/REALITY/FinalMask), VMess, Trojan, Shadowsocks, Hysteria 1/2, TUIC, AnyTLS, Mieru, Snell, NaïveProxy (Cronet), TrustTunnel, ShadowTLS, WireGuard / AmneziaWG (with QUIC signature generator), Cloudflare WARP MASQUE, OpenVPN, OpenConnect (with interactive MFA), SSH, SOCKS4/4a/5, HTTP/HTTPS, DNSTT/VayDNS/Slipnet, MasterDNS/StormDNS, Direct, Chain, Auto-Selector, and schema-validated Custom sing-box / Xray JSON configs.
- **Security, Privacy & Reliability**
  - **Android Keystore AES-256-GCM** encrypted OTP storage with automatic migration & zero-wipe of legacy plaintext files.
  - **Power-Aware Background Tunnel Health Monitor**: Adaptive screen-off cadence (180s–300s), escalating soft→full recovery with circuit breaker, and Doze-wake probing.
  - Zero ads, zero analytics, zero telemetry; `allowBackup="false"`; automatic debug config redaction; cleartext restriction; YAML nesting DoS protection.

---

## Supported Architectures & Android Versions

- **Minimum Android**: Android 7.0 (API 24) — targeting Android 15 (API 35), compiled with SDK 36.
- **ABIs**: `arm64-v8a` (primary), `armeabi-v7a`, `x86_64`, plus a **universal APK**.

---


Android shows its VPN permission dialog the first time you choose **Connect** in Tun mode. After declining, choose **Connect** again to retry.

---

## Screenshots

Authentic Android 14 emulator captures are generated with each successful CI run, including the main screen, Bypass Iran, routing, traffic history, landscape, settings, About and launcher. Open the [latest successful Throid workflow run](https://github.com/lvlahti/Throid/actions/workflows/ci.yml) and download its `throid-screenshots` artifact. Earlier captures are retained in Git history rather than displayed as the current branding.

---

## Documentation

| Document | Purpose |
| --- | --- |
| [docs/BRANDING_AND_LICENSING.md](docs/BRANDING_AND_LICENSING.md) | Official green logo provenance, asset generation, and third-party artwork/trademark notices |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Two-process architecture, `ThroneCore.aar` JNI/Go bridge, Room DB, AIDL IPC |
| [docs/FEATURE_PARITY.md](docs/FEATURE_PARITY.md) | Complete Throne Desktop vs. Throid feature-parity matrix |
| [docs/UI_UX.md](docs/UI_UX.md) | Visual identity, Desktop theme tokens, mobile adaptation guide |
| [docs/BUG_FIXES.md](docs/BUG_FIXES.md) | Audited upstream bugs, root causes, fixes, and regression tests |
| [docs/BUILD.md](docs/BUILD.md) | Building `ThroneCore.aar` and APKs locally and in GitHub Actions |
| [docs/TESTING.md](docs/TESTING.md) | Automated unit/regression test suites and device verification instructions |
| [docs/UPSTREAM.md](docs/UPSTREAM.md) | Pinned upstream repositories, commit hashes, and sync strategy |
| [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md) | Transparent report of platform limitations and remaining gaps |
| [SECURITY.md](SECURITY.md) | Vulnerability reporting policy and security architecture |
| [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) | Third-party dependencies, icons, fonts, and license compliance |
| [CHANGELOG.md](CHANGELOG.md) | Release and development changelog |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Contribution guidelines |

---

## Upstream Attribution & License

Throid is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE).

Throid builds upon the outstanding open-source work of:
- [Throne Desktop](https://github.com/throneproj/Throne) (GPL-3.0)
- [Throne for Android](https://github.com/throneproj/ThroneForAndroid) (GPL-3.0)
- [sing-box](https://github.com/SagerNet/sing-box) & [throneproj/sing-box](https://github.com/throneproj/sing-box) (GPL-3.0)
- [Xray-core](https://github.com/XTLS/Xray-core) & [throneproj/xray-core](https://github.com/throneproj/xray-core) (MPL-2.0)
- [NekoBoxForAndroid](https://github.com/MatsuriDayo/NekoBoxForAndroid), [SagerNet](https://github.com/SagerNet/SagerNet), and [shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android) (GPL-3.0)
