# Contributing to Renown

Thank you for your interest in contributing to **Renown**!

## Development Principles

1. **Desktop Parity First**: Consult `throneproj/Throne` (Throne Desktop) as the primary UX and feature reference, adapting desktop patterns thoughtfully for touch, portrait/landscape, and tablets.
2. **Maintain Upstream Cleanliness**: Place Renown-specific features in `io.nekohasekai.sagernet.renown.*` whenever possible so future upstream fixes from `ThroneForAndroid` and `Throne` can be integrated cleanly.
3. **No Placeholders or Fake Data**: Every feature, metric, button, and diagnostic must reflect genuine networking and system state.
4. **Security & Privacy**: Never add telemetry, analytics, tracking, hardcoded credentials, or insecure defaults.
5. **GPL-3.0 Compliance**: Preserve all existing copyright headers and upstream attributions. All contributions are licensed under GPL-3.0.

## Workflow

1. Fork the repository and branch from `develop`:
   ```bash
   git checkout -b feat/your-feature develop
   ```
2. Build `ThroneCore.aar` and required assets following [docs/BUILD.md](docs/BUILD.md).
3. Make small, focused commits with clear commit messages.
4. Add unit or regression tests for all bug fixes and new logic under `app/src/test/`.
5. Verify locally before opening a pull request:
   ```bash
   ./gradlew :app:testOssDebugUnitTest :app:lintOssDebug
   ```
6. Open a pull request against `develop` describing the motivation, changes, and verification steps.
