# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in **Throid** (such as a VPN/DNS traffic leak, credential exposure, privilege escalation, or parser crash/DoS), please report it responsibly:

1. **Do not** open a public GitHub issue with exploit details before a fix is available.
2. Use GitHub's private **Security Advisories** feature at `https://github.com/lvlahti/Throid/security/advisories/new`, or contact the repository maintainer privately via GitHub (`@lvlahti`).
3. Include:
   - Affected Throid version and Android version / device model.
   - Steps to reproduce or a minimal anonymized configuration.
   - Expected vs. actual security behavior and impact assessment.

We aim to acknowledge reports within 72 hours and coordinate fixes and disclosures promptly. Vulnerabilities originating in upstream `ThroneCore` (`sing-box` / `Xray-core`) will be coordinated with upstream maintainers as appropriate.

---

## Security Architecture & Hardening Measures

Throid treats user privacy and security as first-class engineering requirements:

1. **Zero Telemetry / Zero Trackers**
   - No advertisements, analytics SDKs, crash-reporting trackers, or third-party telemetry servers.
   - The app only contacts endpoints explicitly configured or triggered by the user (user proxy servers, user subscriptions, user WebDAV servers, chosen exit-IP/speed/service check URLs, optional rule-set mirrors, and GitHub Releases for optional update checks on the `oss` flavor).
2. **Credential Storage & Cloud Backup Protection**
   - `android:allowBackup="false"` is enforced in `AndroidManifest.xml`, and `backup_rules.xml` / `backup_descriptor.xml` explicitly exclude all databases (`sager_net.db`) and shared preferences from Google Cloud Backup and automatic device transfers.
   - OTP secrets are stored in the encrypted `renown_otp.enc` file in app-private storage (`filesDir`), with Android Keystore-backed encryption, atomic writes and backup exclusions. Legacy `renown_otp.json` is retained only for migration compatibility.
3. **Log Secret Redaction**
   - Generated sing-box and Xray configurations are passed through `LogRedactor` before being written to debug logs (`ProxyInstance.kt`), preventing plaintext proxy passwords, UUIDs, WireGuard/SSH private keys, and API secrets from persisting in `core.log`.
   - Log export (`LogExport`) defaults to redacting secrets and offers optional destination redaction.
4. **Network Security Configuration**
   - `network_security_config.xml` sets `<base-config cleartextTrafficPermitted="false">` and trusts system CAs only.
   - Cleartext HTTP is scoped strictly to local loopback (`127.0.0.1`, `localhost`) for the in-process core API / dashboard and `ip-api.com` (optional exit-IP lookup provider).
   - The in-app updater (`UpdateChecker` / `UpdateVerifier`) enforces verified TLS (`allowInsecure = false`), verifies SHA-256 checksums, package name, monotonic version code, and APK signing certificate parity (plus optional pinned `UPDATE_SIGNER_SHA256`).
5. **Component & IPC Protection**
   - Cross-process service broadcasts require the signature-level permission `${applicationId}.SERVICE`.
   - `BootReceiver` strictly validates `intent.action == Intent.ACTION_BOOT_COMPLETED`.
   - `QuickToggleShortcut` validates that any requested `profile` ID exists in `SagerDatabase` before mutating `DataStore.selectedProxy`.
   - `FileProvider` is restricted strictly to `cache/log`, `cache/backup`, and `cache/diagnostics`.
6. **Input Validation & Parser Hardening**
   - `ClashYaml` subclasses SnakeYAML's `SafeConstructor` (neutralizing arbitrary object instantiation / CVE-2022-1471) and enforces a strict nesting depth cap (`MAX_NESTING_DEPTH = 64`) and alias limit to prevent `StackOverflowError` DoS attacks (CVE-2022-25857).
   - Imported profiles, QR codes, subscriptions, `otpauth://` URIs, and custom sing-box/Xray JSON configs are validated before use.
7. **VPN & DNS Leak Considerations**
   - `strict_route = true` and `dns_mode = "hijack"` are enforced on the Android TUN inbound.
   - When IPv6 is disabled (`vpnIpv6 = false`), no IPv6 address or `allowFamily(AF_INET6)` is added to `VpnService.Builder`, preventing silent IPv6 bypass on Android 13+.
   - Users requiring strict leak prevention against app startups before VPN connection should enable Android's built-in **Always-on VPN** and **Block connections without VPN (Lockdown)** in system VPN settings (accessible directly from Throid Settings → General).
   - Optional insecure settings (such as global `allowInsecure` / `skip_cert` or `allowBypass`) are disabled by default and clearly labeled.
