# Upstream References & Sync Strategy

Renown is an independent GPL-3.0 derivative project built with transparent tracking of upstream commits so bug fixes and core improvements can be integrated cleanly.

## Pinned Upstream Revisions

| Repository | Role | Pinned Commit Hash | Date / Version |
| --- | --- | --- | --- |
| [`throneproj/Throne`](https://github.com/throneproj/Throne) | Primary UX/feature reference & `ThroneCore.aar` Go core source (`core/mobile`) | `44e16c06269013bc780b902979735795cd0ad812` | Dec 2026 (sing-box `v1.15.0-alpha.17` / Throne fork `v1.11.16-20261206`) |
| [`throneproj/ThroneForAndroid`](https://github.com/throneproj/ThroneForAndroid) | Secondary technical foundation (Android VpnService, AIDL, Room schema, config builders) | `031a0ab7e834eb7388cf741d4f8779ca9c5b556c` | v2.1.1 (Dec 2026) |
| [`throneproj/routeprofiles`](https://github.com/throneproj/routeprofiles) | Bundled routing profiles & rule-set catalog (`srslist.h`) | `rule-set` / `profile` branches | Fetched at build time |
| [`SagerNet/sing-box-dashboard`](https://github.com/SagerNet/sing-box-dashboard) | Bundled local WebView dashboard | `gh-pages` branch | Fetched at build time |

The pinned `ThroneCore` commit hash is recorded in `nb4a.properties` (`THRONE_CORE_REF`) and embedded into `BuildConfig.THRONE_CORE_REF` (visible and copyable in **Settings / About**).

## Syncing Future Upstream Improvements

1. **Core Updates (`ThroneCore.aar`)**: Update `THRONE_CORE_REF` in `nb4a.properties`, verify `core/mobile` API compatibility, rebuild `ThroneCore.aar` and `sing-box.json`, and run unit + integration checks.
2. **Android Fixes (`ThroneForAndroid`)**: Because Renown's independent features live under `io.nekohasekai.sagernet.renown.*`, upstream protocol editors, `ConfigGenerator`, and `VpnService` fixes can be cherry-picked cleanly with minimal merge conflicts.
3. **License & Attribution Hygiene**: Never strip upstream copyright headers or `AUTHORS` entries when syncing or refactoring files.
