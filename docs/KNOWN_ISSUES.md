# Known Issues & Platform Limitations

Renown strives for complete transparency about Android platform constraints and remaining limitations compared with Throne Desktop.

## Android Platform Limitations (Inherently Different from Windows Desktop)

1. **System-Wide Firewall Kill Switch (`core/internal/guard`)**:
   - Windows Throne uses Windows Filtering Platform (WFP); Linux uses `nftables`; macOS uses `pfctl`. Non-root Android apps cannot install OS-level packet filters.
   - **Android Equivalent**: Enable Android's native **Always-on VPN** and **Block connections without VPN (Lockdown)** in system VPN settings (accessible directly from Renown **Settings → General → Always-on VPN**).
2. **Extra Core (`extracore`) External Binaries**:
   - Android 10+ (API 29+) enforces W^X (`noexec` on app writable directories), preventing execution of arbitrary user-supplied binaries. Unsupported on Android.
3. **Tailscale Endpoint & Auxiliary Routing VPN Endpoints**:
   - Android `VpnService` permits only a single active TUN interface per app; `tailscale` and secondary auxiliary OpenVPN/OpenConnect routing endpoints are not supported.
4. **Raw-Socket TLS Spoof**:
   - Forged TCP packet crafting (`wrong-sequence`, `wrong-checksum`, etc.) requires `CAP_NET_RAW` / root privileges unavailable to unprivileged Android apps.
5. **Raw Throne Desktop JSON Routing Profiles**:
   - Desktop-authored raw JSON routing profiles are preserved intact in SQLite for lossless `.thrbackup` round-tripping with Throne Desktop, but cannot be edited or executed directly on Android (a clear notice is shown and the fallback structured profile is used).

## Remaining Feature & Verification Gaps

1. **Historical Time-Series Traffic Database**:
   - `TrafficHistoryFragment` aggregates real cumulative per-profile and per-group traffic from `sager_net.db` (matching Desktop #2221 & Android #189), rather than maintaining a separate hourly/daily `throne_stats.db` time-bucket table.
2. **Active Connections Process Icons & API Requirement**:
   - `ConnectionsFragment` requires the local Core API (sing-box API or Clash API) to be enabled in **Settings → Core**; when disabled, it displays clear actionable instructions rather than fake data.
3. **Upstream Front Proxy Stale Socket Behavior (#192)**:
   - On Android, TCP/QUIC connections established by third-party apps *before* VPN startup may linger on the underlying cellular network until the app reconnects or Android Lockdown VPN is enabled. Enabling **Block connections without VPN** in Android VPN settings prevents pre-existing sockets from bypassing the tunnel.
4. **Physical Device / Emulator Runtime Verification**:
   - Automated JVM unit, regression, and security tests plus Android Lint and APK compilation are verified in this environment. Live on-device VPN tunneling, network handoffs, Huawei PowerGenie behavior (#187/#195), and UI instrumentation tests require an Android device or emulator and are marked unverified in [docs/TESTING.md](TESTING.md).
5. **Release Signing Keystore**:
   - No private release signing keystore is committed to the repository. Local and unconfigured CI builds produce installable, debug-signed APKs; configuring GitHub Secrets (`SIGNING_KEYSTORE_B64`, etc.) enables signed release builds automatically.
