# Building Renown

## Prerequisites

- **JDK**: Java 17 or Java 21 (bytecode targets Java 17)
- **Android SDK**: `compileSdk = 36`, `build-tools;35.0.1`, `platform-tools`
- **Android NDK**: `28.2.13676358`
- **Go**: `1.27.4` (for building `ThroneCore.aar` from `throneproj/Throne/core/mobile`)
- **gomobile & gobind**: `github.com/sagernet/gomobile@v0.1.13`
- **Python 3**: for `buildScript/dashboard_css.py` and `buildScript/release_assets.py`

> **Windows Note:** Ensure `ANDROID_NDK_HOME` contains no spaces (Go's cgo `CC` flag splits on whitespace). If your workspace path contains spaces, create a directory junction (e.g. `mklink /J C:\renown-sdk <sdk-path>`) and point `ANDROID_HOME` / `ANDROID_NDK_HOME` to it.

---

## 1. Build `ThroneCore.aar` and `sing-box.json`

Read the pinned commit hash from `nb4a.properties` (`THRONE_CORE_REF=44e16c06269013bc780b902979735795cd0ad812`):

```bash
git clone https://github.com/throneproj/Throne.git ../Throne
git -C ../Throne checkout 44e16c06269013bc780b902979735795cd0ad812

go install github.com/sagernet/gomobile/cmd/gomobile@v0.1.13
go install github.com/sagernet/gomobile/cmd/gobind@v0.1.13

# Compile native core for arm64-v8a, armeabi-v7a, x86_64
(cd ../Throne && DEST="$PWD/../Renown/app/libs" bash script/build_android.sh)

# Generate sing-box schema asset
TAGS=$(sed -n 's/^TAGS="\(.*\)"$/\1/p' ../Throne/script/build_android.sh)
mkdir -p app/src/main/assets/schema
(cd ../Throne/core && CGO_ENABLED=0 go run -trimpath -ldflags=-checklinkname=0 -tags "$TAGS,with_purego" ./cmd/schemagen -o "$PWD/../../Renown/app/src/main/assets/schema/sing-box.json")
```

## 2. Fetch Bundled Routing Profiles & Dashboard Assets

```bash
# Route profiles & rule-set catalog
mkdir -p app/src/main/assets/routeprofiles/profile
curl -fsSL -o app/src/main/assets/routeprofiles/srslist.h https://raw.githubusercontent.com/throneproj/routeprofiles/rule-set/srslist.h
curl -fsSL https://codeload.github.com/throneproj/routeprofiles/tar.gz/refs/heads/profile | tar -xz --strip-components=1 -C app/src/main/assets/routeprofiles/profile

# Local sing-box dashboard
mkdir -p app/src/main/assets/sb-dashboard
curl -fsSL https://codeload.github.com/SagerNet/sing-box-dashboard/tar.gz/refs/heads/gh-pages | tar -xz --strip-components=1 -C app/src/main/assets/sb-dashboard
python3 buildScript/dashboard_css.py app/src/main/assets/sb-dashboard
```

## 3. Compile, Test, Lint & Build APKs

```bash
# Run JVM unit, security, and regression tests
./gradlew :app:testOssDebugUnitTest

# Run Android Lint (warningsAsErrors = true)
./gradlew :app:lintOssDebug

# Build installable Debug APKs (arm64-v8a, armeabi-v7a, x86_64, universal)
./gradlew :app:assembleOssDebug

# Build Release APKs (signed when SIGNING_* env vars are set)
./gradlew :app:assembleOssRelease
```

APKs are written to `app/build/outputs/apk/oss/{debug,release}/`:
- `Renown-<version>-arm64-v8a[-debug].apk`
- `Renown-<version>-armeabi-v7a[-debug].apk`
- `Renown-<version>-x86_64[-debug].apk`
- `Renown-<version>-universal[-debug].apk`

---

## 4. Release Signing Setup (GitHub Actions)

Never commit `.jks` or `.keystore` files to the repository. Configure these GitHub Repository Secrets for signed release builds:

| Secret Name | Description |
| --- | --- |
| `SIGNING_KEYSTORE_B64` | Base64-encoded PKCS12 / JKS release keystore |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Signing key alias |
| `SIGNING_KEY_PASSWORD` | Key password (optional; defaults to store password) |
| `UPDATE_SIGNER_SHA256` | Optional 64-hex SHA-256 certificate pin for the in-app updater |

When release signing secrets are not configured, CI automatically produces signed debug APKs with `SHA256SUMS` ready for sideloading and testing.
