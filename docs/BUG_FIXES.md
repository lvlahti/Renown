# Audited Bugs, Security Hardening & Fixes

This document records every upstream bug, security vulnerability, and reliability defect identified during our comprehensive audit of `throneproj/ThroneForAndroid` (`031a0ab7`) and `throneproj/Throne` (`44e16c06`), together with root causes, targeted fixes, regression tests, and verification status.

---

## 1. Huawei PowerGenie Freeze & Android 15 `dataSync` 6-Hour FGS Timeout

- **Upstream Reference:** [ThroneForAndroid #187](https://github.com/throneproj/ThroneForAndroid/issues/187), [PR #195](https://github.com/throneproj/ThroneForAndroid/pull/195)
- **Root Cause:** `CoreService` declared `android:foregroundServiceType="dataSync"` and passed `FOREGROUND_SERVICE_TYPE_DATA_SYNC`. Huawei HAware/PowerGenie classifies `dataSync` apps as background sync apps and freezes them seconds after screen-off; Android 15+ also imposes a 6-hour daily foreground quota on `dataSync`.
- **Affected Components:** `app/src/main/AndroidManifest.xml`, `app/src/main/java/io/nekohasekai/sagernet/bg/CoreForeground.kt`
- **Implemented Fix:** Switched `CoreService` to `foregroundServiceType="specialUse"` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="core" />`, replaced `FOREGROUND_SERVICE_DATA_SYNC` with `FOREGROUND_SERVICE_SPECIAL_USE`, and updated `CoreForeground.promote()` to pass `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` on API 34+.
- **Verification:** Manifest merge & compile verified; device battery-saver runtime verification requires Huawei/Android 15 hardware (marked unverified on physical hardware).

---

## 2. Xray Custom Full Config `"throne-bridge"` Hijacking Traffic to `direct`

- **Upstream Reference:** [ThroneForAndroid #194](https://github.com/throneproj/ThroneForAndroid/issues/194)
- **Root Cause:** `Custom.routeXrayListenerRulesViaBridge()` matched every `socks`/`http`/`mixed` inbound in a provider's Xray full config — including dedicated direct-only secondary inbounds (e.g., `"socks-direct"`) — and appended `"throne-bridge"` to an unconditional `{"inboundTag": ["socks-direct", "dns-inbound"], "outboundTag": "direct"}` rule sitting above `balancerTag: Auto_Balancer`, routing 100% of user traffic `direct`.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/outbound/types/Custom.kt`
- **Implemented Fix:** Detected `direct`/`freedom` outbound tags and skipped injecting `"throne-bridge"` into unconditional direct-only listener rules (rules with no destination/content filters routing solely to `direct`/`freedom`) whenever proxy or balancer rules exist in the config.
- **Regression Test:** `SecurityAndRegressionTest.xrayFullConfigBridgeDoesNotHijackDirectOnlyRule` (reproduces exact anonymized config from #194).
- **Verification:** Automated JUnit regression test.

---

## 3. Incorrect Lexicographical Sorting of IP Addresses in Connections View

- **Upstream Reference:** [Throne #2240](https://github.com/throneproj/Throne/issues/2240)
- **Root Cause:** Sorting IP address strings alphabetically orders `"10.0.0.10"` before `"10.0.0.2"`.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/renown/connections/IpAddressComparator.kt`, `ConnectionsFragment.kt`
- **Implemented Fix:** Implemented byte-level numeric IPv4/IPv6 comparison (`IpAddressComparator`) without triggering DNS lookups, sorting IPv4 numerically before IPv6 and valid IPs before hostnames.
- **Regression Test:** `IpAddressComparatorTest`
- **Verification:** Automated JUnit regression test.

---

## 4. Plaintext Secrets Exposed via Android Cloud Backup (`allowBackup="true"`)

- **Upstream Reference:** Renown Security Audit (`AndroidManifest.xml`, `backup_rules.xml`, `backup_descriptor.xml`)
- **Root Cause:** `android:allowBackup="true"` explicitly included `sager_net.db` and `sager_net.db-wal` in `<cloud-backup>` and `<device-transfer>`, uploading plaintext proxy credentials, UUIDs, WireGuard/SSH private keys, WebDAV passwords, inbound passwords, and API secrets to cloud backup.
- **Affected Components:** `AndroidManifest.xml`, `res/xml/backup_rules.xml`, `res/xml/backup_descriptor.xml`
- **Implemented Fix:** Set `android:allowBackup="false"`, `android:fullBackupOnly="false"`, and explicitly excluded all databases and shared preferences in `backup_rules.xml` and `backup_descriptor.xml`.
- **Verification:** Manifest and resource merge verified.

---

## 5. Unredacted Core Configs Logged to Disk (`core.log`)

- **Upstream Reference:** Renown Security Audit (`ProxyInstance.kt`)
- **Root Cause:** `ProxyInstance.buildConfig()` called `Logs.d(config.coreConfig)` and `Logs.d(config.xrayConfig)` directly, persisting unredacted passwords, UUIDs, private keys, and secrets to `filesDir/core.log` when debug/trace logging was active.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/bg/proto/ProxyInstance.kt`
- **Implemented Fix:** Passed both configs through `LogRedactor(hideDestinations = false).redact(...)` before logging.
- **Regression Test:** `SecurityAndRegressionTest.logRedactorStripsCredentialsFromSingBoxAndXrayConfigs`
- **Verification:** Automated JUnit test.

---

## 6. Global Cleartext HTTP Permitted (`network_security_config.xml`)

- **Upstream Reference:** Renown Security Audit
- **Root Cause:** `<base-config cleartextTrafficPermitted="true"/>` disabled Android cleartext protection app-wide.
- **Affected Components:** `app/src/main/res/xml/network_security_config.xml`
- **Implemented Fix:** Enforced `<base-config cleartextTrafficPermitted="false">` trusting system CAs, scoping cleartext strictly to `127.0.0.1`, `localhost`, and `ip-api.com`.
- **Verification:** Resource merge and Lint verified.

---

## 7. Clash YAML Deep Nesting DoS (`StackOverflowError`, CVE-2022-25857)

- **Upstream Reference:** Renown Security Audit (`ClashYaml.kt`)
- **Root Cause:** `StreamingRead.compose()` and `convert()` recursed over YAML structures without a nesting depth limit on SnakeYAML 1.30, allowing crafted deeply nested YAML subscriptions to crash the `:bg` process with `StackOverflowError`.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/outbound/import/ClashYaml.kt`
- **Implemented Fix:** Added `MAX_NESTING_DEPTH = 64` guard in both `StreamingRead.compose()` and `convert()`, plus `LoaderOptions().maxAliasesForCollections = 50`.
- **Regression Test:** `SecurityAndRegressionTest.clashYamlRejectsExcessiveNestingWithoutStackOverflow`
- **Verification:** Automated JUnit regression test.

---

## 8. Exported `BootReceiver` and `QuickToggleShortcut` Input Hardening

- **Upstream Reference:** Renown Security Audit (`BootReceiver.kt`, `QuickToggleShortcut.kt`)
- **Root Cause:** `BootReceiver.onReceive()` matched `else -> true` for arbitrary Intent actions; `QuickToggleShortcut` wrote arbitrary `profile` IDs into `DataStore.selectedProxy` without checking DB existence.
- **Affected Components:** `BootReceiver.kt`, `QuickToggleShortcut.kt`
- **Implemented Fix:** Restricted `BootReceiver` strictly to `Intent.ACTION_BOOT_COMPLETED`; validated `profileId` exists in `SagerDatabase.proxyDao` in `QuickToggleShortcut`.
- **Verification:** Compile and code audit verified.

---

## 9. `MessageStore` Static `Snackbar` Activity Memory Leak

- **Upstream Reference:** Renown Audit (`MessageStore.kt`)
- **Root Cause:** Static `MessageStore.snackbar` held a strong reference to `Snackbar` (which retains `android.R.id.content` and the host `Activity`) and was never cleared on dismiss.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/ui/MessageStore.kt`
- **Implemented Fix:** Stored `Snackbar` inside `WeakReference`, guarded against finishing/destroyed activities, and cleared the reference in `Snackbar.Callback.onDismissed`.
- **Verification:** Compile and code audit verified.

---

## 10. `ProxyService` Binder & CoroutineScope Leak on Destroy

- **Upstream Reference:** Renown Audit (`ProxyService.kt`)
- **Root Cause:** `ProxyService` did not override `onDestroy()`, leaking `data.binder`'s `CoroutineScope`, `RemoteCallbackList`, and `DataStore.baseService`.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/bg/ProxyService.kt`
- **Implemented Fix:** Overrode `onDestroy()` to clear `DataStore.baseService` (if `=== this`) and call `data.binder.close()`.
- **Verification:** Compile verified.

---

## 11. `BaseService.stopRunner()` Premature Global Ref Clear & Empty `persistStats()`

- **Upstream Reference:** Renown Audit (`BaseService.kt`, `TrafficLooper.kt`)
- **Root Cause:** `DataStore.baseService = null; DataStore.vpnService = null` ran before the `if (data.state == State.Stopping) return` guard and before `killProcesses()` finished, racing with `protect(fd)` during teardown/restart. Additionally, `persistStats()` on `ACTION_SHUTDOWN` was an empty TODO stub.
- **Affected Components:** `BaseService.kt`, `TrafficLooper.kt`
- **Implemented Fix:** Deferred clearing `DataStore.baseService`/`vpnService` until after `killProcesses()` when `!startInPlace`, and implemented `persistStats()` via `TrafficLooper.flushToDatabase()`.
- **Verification:** Compile verified.

---

## 12. `ServiceNotification.show()` vs. `destroy()` Race Condition

- **Upstream Reference:** Renown Audit (`ServiceNotification.kt`)
- **Root Cause:** `show()` did not check `if (closed)` before calling `startForeground()`, and `destroy()` did not guard against duplicate `unregisterReceiver()`.
- **Affected Components:** `ServiceNotification.kt`
- **Implemented Fix:** Added `if (closed) return@useBuilder` inside `show()`, made `destroy()` idempotent, and wrapped `unregisterReceiver(this)` in `runCatching`.
- **Verification:** Compile verified.

---

## 13. `SagerDatabase` Query Executor & `NativeInterface` Callback Stall & `LogcatFragment` Process Leak

- **Affected Components:** `SagerDatabase.kt`, `NativeInterface.kt`, `LogcatFragment.kt`, `MainActivity.kt`
- **Implemented Fixes:**
  - Replaced `GlobalScope.launch` (`Dispatchers.Default`) Room query executor with `Dispatchers.IO.asExecutor()`.
  - Reduced `NativeInterface.checkDefaultInterfaceUpdate` retry stall and short-circuited when network capabilities vanish.
  - Closed `Process` streams and waited/destroyed the `logcat -c` subprocess in `LogcatFragment`.
  - Fixed `MainActivity.changeState()` capturing `previousState` before overwriting `DataStore.serviceState`.
- **Verification:** Compile and Lint verified.

---

## 14. Plaintext OTP Secrets on Disk (`renown_otp.json`) — v1.1.0

- **Audit Finding:** In v1.0.0, `OtpStore` saved TOTP/HOTP secrets in plaintext private JSON (`filesDir/renown_otp.json`) without cryptographic encryption or inter-process locking.
- **Affected Components:** `app/src/main/java/io/nekohasekai/sagernet/renown/otp/OtpStore.kt`
- **Implemented Fix:** Upgraded `OtpStore` to Android Keystore-backed **AES-256-GCM** (`renown_otp.enc`) with random 12-byte IV per write, OS `FileChannel.lock()` cross-process safety, and automatic verified migration + zero-wipe deletion of legacy plaintext `renown_otp.json`.
- **Verification:** `OtpStoreEncryptionTest` (JVM) + `RenownScreenshotTest.verifyKeystoreOtpPersistence` (real Android Keystore on API 34 emulator).

---

## 15. Screen-Off Tunnel Health Monitor Blind Spot & Unbounded Coroutine Scope — v1.1.0

- **Audit Finding:** `TunnelHealthMonitor` skipped all probes while the screen was off, never cancelled its internal coroutine scope, and only performed a single soft reset level.
- **Affected Components:** `TunnelHealthMonitor.kt`, `BaseService.kt`, `settings_general.xml`
- **Implemented Fix:** Implemented adaptive power-aware background cadence when screen is off (3× base interval, clamped 180s–300s), escalating recovery (`SOFT_RESET` via `resetNetwork()` → `FULL_RECONNECT` via `SagerNet.reloadService()`), sliding-window circuit breaker (max 3 full reconnects per 15 minutes), immediate probe trigger on Doze wake (`triggerImmediateCheck()`), owned `CoroutineScope` properly cancelled in `stop()`, and exposed interval configuration in General Settings.
- **Verification:** `TunnelHealthBackoffTest` (JVM unit & policy tests).

---

## 16. Silent Fallback on Incompatible Raw Desktop Routing Profiles — v1.1.0

- **Audit Finding:** Selecting or executing a raw JSON routing profile imported from Throne Desktop previously fell back silently to a structured fallback profile without informing the user.
- **Affected Components:** `RawRouteValidator.kt`, `ConfigGenerator.kt`, `RouteManager.kt`, `RouteFragment.kt`, `DesktopMenuController.kt`
- **Implemented Fix:** Validated raw desktop JSON profiles explicitly against Android sing-box capabilities. Compatible raw profiles now execute directly via `ConfigGenerator.buildRawRouteSection()`. Incompatible raw profiles (referencing desktop-only `process_path`, `tls_spoof`, `preferred_by`, local rule-sets, or unknown outbounds) fail explicitly with human-readable diagnostics and require explicit user confirmation before switching to Default.
- **Verification:** `OfficialRoutePresetsTest` (JVM tests covering valid compilation and invalid field rejection).

---

## 17. Theme Background Override & Service Lifecycle Leaks — v1.1.0

- **Affected Components:** `values/themes.xml`, `ProxyInstance.kt`, `VpnService.kt`
- **Implemented Fixes:**
  - Fixed `Theme.SagerNet.ThroneQDark` and `Theme.SagerNet.ThroneBlackSoft` inheriting DayNight light window backgrounds when system Day mode was active.
  - Cancelled `ProxyInstance.looperScope` during `close()` to prevent coroutine leaks across reconnects.
  - Guarded `VpnService.onDestroy()` with `if (DataStore.vpnService === this) DataStore.vpnService = null` to prevent an old dying service from nulling a newly started instance.
- **Verification:** Compile, Lint, and emulator verification.
