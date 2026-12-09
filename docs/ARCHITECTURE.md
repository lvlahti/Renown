# Renown Software Architecture

## 1. Architectural Strategy

Renown preserves the battle-tested two-process native Android + Go core architecture established by **Throne for Android** and **Throne Desktop**, while introducing a dedicated `io.nekohasekai.sagernet.renown.*` feature namespace for Renown's Desktop-parity screens, services, and UI adaptations. This keeps networking strictly separated from presentation and ensures future upstream fixes from `throneproj/Throne` and `throneproj/ThroneForAndroid` can be integrated cleanly without a rewrite.

```mermaid
flowchart TB
    subgraph UI["Main Process (com.lvlahti.renown)"]
        MA[MainActivity & Navigation Drawer]
        CF[ConfigurationFragment + Throne Quick Bar]
        RP[Renown Parity Screens: Connections / Runtime Stats / Traffic History / OTP Manager / Command Palette]
        DBUI[Room SQLite WAL Reader/Writer]
    end

    subgraph IPC["Cross-Process Boundaries"]
        AIDL[ISagerNetService / ICoreService AIDL]
        BC[Signature-Protected Broadcasts]
        API[Loopback HTTP REST 127.0.0.1]
    end

    subgraph BG["Background Core Process (com.lvlahti.renown:bg)"]
        VPN[VpnService / ProxyService]
        CS[CoreService - specialUse FGS]
        PI[ProxyInstance + TrafficLooper + TunnelHealthMonitor]
        JNI[ThroneCore.aar - gomobile JNI]
        SB[sing-box + Xray-core + WireGuard + OpenVPN + OpenConnect + Cronet]
    end

    MA --> CF
    MA --> RP
    UI <--> AIDL <--> BG
    UI <--> BC <--> BG
    RP <--> API <--> SB
    VPN --> PI --> JNI --> SB
    CS --> JNI
```

---

## 2. Process Isolation

1. **Main UI Process (`com.lvlahti.renown`)**
   - Hosts all Activities, Fragments, ViewBinding layouts, Theme management, and Room UI queries.
   - **Never loads `libthrone.so`** (`ThroneCore.aar`), keeping UI memory footprint lean and preventing native core crashes from tearing down UI state.
2. **Core Networking Process (`com.lvlahti.renown:bg`)**
   - Initialized via `CoreRuntime.setup(this)` in `SagerNet.kt`.
   - Hosts `VpnService` (`systemExempted`), `ProxyService` (`systemExempted`), `CoreService` (`specialUse`), `TileService`, `BootReceiver`, `PackageReplacedReceiver`, AppWidgets, `MultiInstanceInvalidationService`, and `RemoteWorkerService`.
   - Runs `sing-box` and in-process `Xray-core` compiled into `app/libs/ThroneCore.aar` from `throneproj/Throne/core/mobile` for `arm64-v8a`, `armeabi-v7a`, and `x86_64`.

---

## 3. Data Persistence & Cross-Platform Compatibility

- **Primary Database (`sager_net.db`, Room v23, WAL mode)**
  - Mirrors Throne Desktop's SQLite data model: `groups`, `profiles`, `route_profiles`, `route_rules`, `settings`, `markers`, `ip_lists`, `ip_list_entries`, `ip_scans`.
  - Uses `Dispatchers.IO.asExecutor()` for Room query execution and `enableMultiInstanceInvalidation()` for cross-process synchronization.
  - Excluded from Android Cloud Backup (`allowBackup="false"`).
- **OTP Store (`filesDir/renown_otp.json`)**
  - App-private JSON file with atomic temp-file replacement storing RFC 6238 / 4226 OTP accounts, excluded from cloud backup and never written to logs.
- **Cross-Platform Backup Format (`.thrbackup` v2)**
  - Binary `THRN` container (`QDataStream` LittleEndian) compatible with Throne Desktop for selective local and WebDAV backup/restore.

---

## 4. Networking & VPN Lifecycle

- **`BaseService.Interface` + `CoreLifecycle` Single-Thread Executor**: Serializes `box.init()`, `launch()`, and `close()` off the main looper so teardown and startup never overlap.
- **`VpnService`**: Configures `android.net.VpnService.Builder` exclusively from sing-box's generated `TunOptions` (`mtu`, IPv4/IPv6 addresses, DNS hijack, `strict_route = true`, `excludeRoute` on API 33+ / pre-split ranges below, per-app include/exclude packages, optional HTTP proxy, `allowBypass`, `setMetered`, `setUnderlyingNetworks`).
- **`DefaultNetworkListener` + `NativeInterface`**: Tracks default network transitions (Wi-Fi ↔ cellular) and triggers `box.resetNetwork()` when enabled.
- **`TunnelHealthMonitor`**: Optional screen-on reachability probe with bounded exponential backoff recovery (`box.resetNetwork()`).
- **Doze & Screen-Off Efficiency**: `ServiceNotification` pauses speed polling and notifies `Mobile.setScreenOff(true)` on screen off; `BaseService` calls `box.pause()` / `box.wake()` on `ACTION_DEVICE_IDLE_MODE_CHANGED`.

---

## 5. UI Framework Decision

Renown retains **AndroidX XML Views + ViewBinding + Material Components**, matching `ThroneForAndroid`'s mature, low-overhead UI layer. Avoiding an unnecessary Jetpack Compose rewrite preserves compatibility across 30+ protocol editors, fast cold startup, lean APK size, and clean upstream mergeability while enabling custom canvas views (`ServiceButton` mode rings, `LiveChartView`) and Throne Desktop's 5 bundled theme palettes.
