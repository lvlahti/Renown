# Testing Strategy & Verification Report

## Automated JVM Test Suites (`app/src/test/`)

Run all JVM unit, security, and regression tests with:

```bash
./gradlew :app:testOssDebugUnitTest
```

| Test Class | Coverage | Status |
| --- | --- | --- |
| `TotpGeneratorTest` | RFC 6238 SHA-1 & SHA-256 official test vectors, Base32 validation, `otpauth://` parsing/round-trip, invalid scheme rejection, `{{otp:Name}}` expansion | Automated JVM |
| `IpAddressComparatorTest` | Regression test for Throne Desktop #2240 numeric IPv4/IPv6 sorting | Automated JVM |
| `CoreApiClientTest` | sing-box / Clash `/connections` JSON parser, traffic totals, null/empty resilience | Automated JVM |
| `TunnelHealthBackoffTest` | `TunnelHealthMonitor.BackoffPolicy` (Android #184): consecutive failure threshold, bounded exponential backoff, reset on recovery | Automated JVM |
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

`lint` is configured with `warningsAsErrors = true` and `checkAllWarnings = true`.

---

## Device & Emulator Verification (Manual / Physical Hardware Checklist)

Because the build environment has no attached physical Android device or running AVD emulator, live on-device VPN and UI instrumentation tests are **unverified** in this environment and must be executed on a device or Android emulator:

```bash
# Install arm64-v8a or universal APK on device/emulator
adb install -r app/build/outputs/apk/oss/debug/Renown-1.0.0-universal-debug.apk

# Verify VPN establishment, IPv4/IPv6 routing, DNS hijack, and profile switching
adb logcat -s SagerNetVpnService:I CoreLifecycle:I
```

Recommended on-device verification scenarios:
1. Connect/disconnect across VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard, and OpenConnect profiles against a controlled test server.
2. Verify screen rotation, portrait/landscape, tablet layout, and RTL locale (`fa_IR` / `ar_SA`).
3. Verify Wi-Fi ↔ cellular switching, airplane mode toggle, Doze idle/wake, and Always-On + Lockdown VPN mode.
4. Verify `.thrbackup` round-trip export from Throne Desktop → import into Renown (and reverse).
5. Verify OTP Manager live codes and `{{otp:Name}}` expansion during OpenVPN/OpenConnect MFA sign-in.
6. Verify Native Connections screen (`127.0.0.1` Core API enabled), Runtime Stats live CPU/RAM/uptime, and Traffic History per-profile & per-group aggregation.
