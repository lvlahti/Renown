# Testing Strategy & Verification Report

## Automated JVM Test Suites (`app/src/test/`)

Run all JVM unit, security, and regression tests with:

```bash
./gradlew :app:testOssDebugUnitTest
```

| Test Class | Coverage | Status |
| --- | --- | --- |
| `OfficialRoutePresetsTest` | All 8 official `throneproj/routeprofiles` presets (`Bypass Iran`, `Bypass China`, `Bypass Russia`, `Default`, etc.), rule ordering, `RawRouteValidator` compatibility/rejection | Automated JVM |
| `OtpStoreEncryptionTest` | AES-256-GCM authenticated encryption round-trip, tamper rejection, unique IVs, plaintext leakage prevention | Automated JVM |
| `TrafficTimeSeriesTest` | 5-minute bucket alignment, multi-profile aggregation over `1H`/`24H`/`7D`/`30D` ranges, Proxy vs Direct split | Automated JVM |
| `ServerTableConfigTest` | Desktop server table column visibility persistence, sort cycling, compact row mode | Automated JVM |
| `TunnelHealthBackoffTest` | `TunnelHealthMonitor.BackoffPolicy` (Android #184): consecutive failure threshold, bounded backoff, screen-off adaptive cadence (180s–300s), escalating soft→full recovery & circuit breaker | Automated JVM |
| `TotpGeneratorTest` | RFC 6238 SHA-1 & SHA-256 official test vectors, Base32 validation, `otpauth://` parsing/round-trip, invalid scheme rejection, `{{otp:Name}}` expansion | Automated JVM |
| `IpAddressComparatorTest` | Regression test for Throne Desktop #2240 numeric IPv4/IPv6 sorting | Automated JVM |
| `CoreApiClientTest` | sing-box / Clash `/connections` JSON parser, traffic totals, null/empty resilience | Automated JVM |
| `SecurityAndRegressionTest` | Regression test for Android #194 (`throne-bridge` direct-only hijack), CVE-2022-25857 YAML depth DoS, `LogRedactor` secret scrubbing | Automated JVM |
| `CommandPaletteFilterTest` | Multi-token fuzzy search over profiles, groups, actions, and screens | Automated JVM |
| `ThrBackupTest` | `.thrbackup` v2 cross-platform backup/restore archive parsing & integrity | Automated JVM |
| `CountryRulesTest` | Subscription exit-country include/exclude filter rules | Automated JVM |
| `TestSettingsContractTest` | Core test URL, timeout, and concurrency defaults contract | Automated JVM |
| `WrappedHostResolverTest` | Host/IPv6 bracket normalization | Automated JVM |
| `ReleaseNotesTest` | Markdown changelog extraction for in-app updater | Automated JVM |

---

## Static Analysis & Lint

```bash
./gradlew :app:lintOssDebug
```

`lint` runs with `abortOnError = true` and `checkAllWarnings = true`.

---

## Android Emulator Instrumentation & Screenshot Verification (CI)

`app/src/androidTest/java/io/nekohasekai/sagernet/RenownScreenshotTest.kt` runs automatically on an API 34 `x86_64` Android Emulator (Pixel 6 profile, KVM-accelerated) in GitHub Actions (`.github/workflows/ci.yml` → `emulator-ui-tests`), verifying:

1. Desktop 5-menu bar, square Start/Stop button, Server Table, and integrated Monitoring Panel in **Portrait** and **Landscape**.
2. 1-tap **Bypass Iran** activation directly from the main bar (`OfficialRoutePresets.isBypassIranActive(...)`).
3. Desktop **Routing** menu hierarchy and official presets.
4. Real Room v24 `traffic_samples` time-series chart rendering in the Monitoring Panel.
5. Desktop tabbed **Settings** workstation (Basic & Routing tabs) and **About** screen green logo.
6. Android Keystore AES-256-GCM OTP persistence (`renown_otp.enc` verified non-plaintext on disk).
7. Official green launcher icon in the Android App Drawer.

---

The emulator also runs `VpnConsentTest` on an installation with no VPN consent. It imports a profile and fetches a loopback subscription, dismisses and reopens Android’s consent dialog, then accepts and checks for an active VPN network. It stops and reconnects without a second prompt, then imports another profile. `CoreServiceAndConnectivityTest` covers cold core binding, real HTTP CONNECT proxy traffic, and live traffic samples.

## Physical Hardware Verification (Manual Checklist)

Live physical-network VPN tunneling, Wi-Fi ↔ cellular handoffs, and Huawei PowerGenie screen-off soak tests cannot be fully simulated in a CI emulator and should be verified on physical Android devices:

```bash
adb install -r Throid-1.1.0-arm64-v8a-debug.apk
adb logcat -s SagerNetVpnService:I CoreLifecycle:I TunnelHealthMonitor:I
```
