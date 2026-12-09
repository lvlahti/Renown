# Renown

**Renown** is a full-featured, open-source, native Android VPN and proxy client inspired directly by **Throne Desktop** (`throneproj/Throne`) and engineered on the native Android & `ThroneCore` (`sing-box` + `Xray-core`) foundation of **Throne for Android** (`throneproj/ThroneForAndroid`).

> **Independent Derivative Notice:** Renown (`com.lvlahti.renown`) is an independent GPL-3.0 derivative project maintained at [lvlahti/Renown](https://github.com/lvlahti/Renown). It is **not** an official release of the Throne project. Full attribution and upstream commit references are preserved in [docs/UPSTREAM.md](docs/UPSTREAM.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

## Highlights

- **Throne Desktop Visual Identity, Redesigned for Mobile**
  - Ships all 5 authentic Throne Desktop themes (**QDarkStyle Dark Slate** as default, **BlackSoft**, **FlatGray**, **LightBlue**, **SoftPink**) alongside system night mode, AMOLED black overlay, and Android 12+ Monet dynamic color.
  - Custom mode-ring animated Start/Stop control reflecting Throne Desktop's status colors (**VPN/TUN Crimson**, **Proxy Blue**, **Connecting Amber**, **Idle Royal Gold**).
  - Compact mobile Home quick-control strip (1-tap VPN/Proxy mode toggle, active Routing Profile switcher, Exit-Through Direct/WARP chip, AdBlock toggle, searchable Quick Group Switcher, and Desktop-style **Command Palette**).
  - Original Renown royal crown-shield adaptive launcher icon, monochrome Android 13+ themed icon, notification/Quick Settings tile icon, and branded splash screen.
- **Complete Protocol & Core Support (`ThroneCore` — `sing-box` + `Xray-core`)**
  - 26 protocol & outbound types: VLESS (sing-box & Xray XHTTP/XDRIVE/mKCP/REALITY/FinalMask), VMess, Trojan, Shadowsocks, Hysteria 1/2, TUIC, AnyTLS, Mieru, Snell, NaïveProxy (Cronet), TrustTunnel, ShadowTLS, WireGuard / AmneziaWG (with QUIC signature generator), Cloudflare WARP MASQUE, OpenVPN, OpenConnect (with interactive MFA), SSH, SOCKS4/4a/5, HTTP/HTTPS, DNSTT/VayDNS/Slipnet, MasterDNS/StormDNS, Direct, Chain, Auto-Selector, and schema-validated Custom sing-box / Xray JSON configs.
- **Desktop Feature Parity Built Natively for Android**
  - **Native Active Connections Viewer** with real-time search, numeric IPv4/IPv6 sorting, traffic totals, connection inspection, and one-tap close/close-all.
  - **Native Runtime Stats Dashboard** displaying active profile/group/mode/uptime, routing profile, Exit-Through state, live Proxy & Direct speeds, Core process CPU & RAM, database size, and protection status.
  - **Traffic History Statistics** with per-profile and per-group aggregation, proportional bars, quick stats toggle, and counter reset.
  - **Built-in OTP Manager (TOTP / HOTP)** with RFC 6238 / 4226 generation, `otpauth://` URI import, 1-tap copy, and `{{otp:Name}}` automatic placeholder expansion in OpenVPN/OpenConnect MFA challenges.
  - **Automatic VPN Tunnel Health Monitor** with screen-on gating and bounded exponential backoff recovery.
  - **Full Throne Desktop Compatibility**: `.thrbackup` (v2) local & WebDAV backup/restore, `throne://` & `renown://` deep links, Clash YAML / Base64 / JSON / `.ovpn` / WireGuard `.conf` / QR imports, Route Tester, WARP Endpoint Finder, and DNS Resolver Scanner.
- **Security & Privacy First**
  - Zero ads, zero analytics, zero telemetry, zero tracking SDKs.
  - Cloud backup of `sager_net.db` explicitly disabled (`allowBackup="false"`).
  - Sensitive credentials/keys automatically redacted before debug config logging.
  - Cleartext traffic restricted by default via `network_security_config.xml`.
  - YAML nesting depth DoS protection and hardened intent/shortcut validation.

---

## Supported Architectures & Android Versions

- **Minimum Android**: Android 7.0 (API 24) — targeting Android 15 (API 35), compiled with SDK 36.
- **ABIs**: `arm64-v8a` (primary), `armeabi-v7a`, `x86_64`, plus a **universal APK**.

---

## Documentation

| Document | Purpose |
| --- | --- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Two-process architecture, `ThroneCore.aar` JNI/Go bridge, Room DB, AIDL IPC |
| [docs/FEATURE_PARITY.md](docs/FEATURE_PARITY.md) | Complete Throne Desktop vs. Renown feature-parity matrix |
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

Renown is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE).

Renown builds upon the outstanding open-source work of:
- [Throne Desktop](https://github.com/throneproj/Throne) (GPL-3.0)
- [Throne for Android](https://github.com/throneproj/ThroneForAndroid) (GPL-3.0)
- [sing-box](https://github.com/SagerNet/sing-box) & [throneproj/sing-box](https://github.com/throneproj/sing-box) (GPL-3.0)
- [Xray-core](https://github.com/XTLS/Xray-core) & [throneproj/xray-core](https://github.com/throneproj/xray-core) (MPL-2.0)
- [NekoBoxForAndroid](https://github.com/MatsuriDayo/NekoBoxForAndroid), [SagerNet](https://github.com/SagerNet/SagerNet), and [shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android) (GPL-3.0)
