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
5. **Desktop-Only Fields in Raw Throne Desktop JSON Routing Profiles**:
   - Compatible raw JSON routing profiles imported from Throne Desktop are now validated by `RawRouteValidator` and executed directly by `ConfigGenerator.buildRawRouteSection()`.
   - Raw profiles that depend on desktop-only sing-box fields (`process_path`, `process_path_regex`, `tls_spoof`, `preferred_by`, or local `type: "local"` rule-sets) cannot execute on Android and now display an explicit diagnostic error requiring user confirmation before switching to Default — never silently falling back to direct traffic.

## Remaining Feature & Verification Gaps

1. **Active Connections Process Icons & API Requirement**:
   - The integrated monitoring panel's **Connections** tab and `ConnectionsFragment` require the local Core API (sing-box API or Clash API) to be enabled in **Settings → Basic → Core**; when disabled, clear actionable instructions are displayed rather than placeholder data.
2. **Upstream Front Proxy Stale Socket Behavior (#192)**:
   - On Android, TCP/QUIC connections established by third-party apps *before* VPN startup may linger on the underlying cellular network until the app reconnects or Android Lockdown VPN is enabled. Enabling **Block connections without VPN** in Android VPN settings prevents pre-existing sockets from bypassing the tunnel.
3. **Physical Hardware & Live VPN Network Soak Verification**:
   - Automated JVM tests (58 tests), Android Lint, APK builds, and Android Emulator UI/Keystore instrumentation tests (`RenownScreenshotTest` on API 34 KVM) are verified in GitHub Actions. Physical Huawei PowerGenie battery-saver behavior (#187/#195) and real-world ISP/cellular-to-Wi-Fi VPN tunnel handoff soak tests require physical Android hardware and cannot be fully emulated in CI.
4. **Release Signing Keystore**:
   - Production release signing secrets (`SIGNING_KEYSTORE_B64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`) are **not** currently configured in GitHub repository secrets, and no private signing keys are committed. CI and Release workflows therefore produce installable, debug-signed APKs (matching v1.0.0 signing compatibility); configuring those secrets automatically enables signed release builds.
5. **Logo Third-Party Artwork / Trademark Permissions**:
   - As documented in [docs/BRANDING_AND_LICENSING.md](BRANDING_AND_LICENSING.md), the user-supplied monochrome logo incorporates a recognizable internet meme face and the geometric Throne crown mark. Asset permissions for public commercial/store redistribution remain unresolved and should be reviewed by the repository owner prior to public store distribution.
