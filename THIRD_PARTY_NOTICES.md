# Third-Party Notices and License Compliance

**Renown** is distributed under the **GNU General Public License v3.0 (GPL-3.0)** (see [LICENSE](LICENSE)).

Renown is an independent derivative project based on **Throne** and **Throne for Android**, and incorporates open-source software, native cores, and libraries from the following projects. All original copyright notices and license headers are preserved.

---

## Primary Upstream Projects

| Project | Repository | License | Role in Renown |
| --- | --- | --- | --- |
| **Throne Desktop** | `https://github.com/throneproj/Throne` | GPL-3.0 | Primary feature/UX reference and `ThroneCore` Go mobile core (`core/mobile`) |
| **Throne for Android** | `https://github.com/throneproj/ThroneForAndroid` | GPL-3.0 | Technical Android foundation, VpnService/IPC architecture, configuration builders |
| **NekoBox for Android** | `https://github.com/MatsuriDayo/NekoBoxForAndroid` | GPL-3.0 | Upstream heritage for Android UI/networking scaffolding |
| **SagerNet** | `https://github.com/SagerNet/SagerNet` | GPL-3.0 | Original Android client architecture and `AUTHORS` contributors |
| **shadowsocks-android** | `https://github.com/shadowsocks/shadowsocks-android` | GPL-3.0 | Original shortcut/service helpers (Copyright Max Lv, Mygod Studio) |

---

## Native Core (`ThroneCore.aar` — Built from Source)

| Component | Repository | License |
| --- | --- | --- |
| **sing-box (Throne fork)** | `https://github.com/throneproj/sing-box` | GPL-3.0 |
| **Xray-core (Throne fork)** | `https://github.com/throneproj/xray-core` | MPL-2.0 |
| **wireguard-go (Throne fork)** | `https://github.com/throneproj/wireguard-go` | MIT |
| **sing / sing-tun / sing-quic / sing-mux / sing-anytls / sing-snell / sing-shadowtls / sing-openconnect / sing-openvpn** | `https://github.com/SagerNet/*` & `https://github.com/throneproj/*` | GPL-3.0 / MIT |
| **utls (Throne fork)** | `https://github.com/throneproj/utls` | BSD-3-Clause |
| **cronet-go (NaïveProxy)** | `https://github.com/sagernet/cronet-go` | BSD-3-Clause |
| **mieru** | `https://github.com/enfein/mieru` | GPL-3.0 |
| **gomobile (SagerNet fork)** | `https://github.com/sagernet/gomobile` | BSD-3-Clause |
| **speedtest-go** | `https://github.com/Mahdi-zarei/speedtest-go` | MIT |
| **sing-box-dashboard** | `https://github.com/SagerNet/sing-box-dashboard` | MIT |
| **routeprofiles** | `https://github.com/throneproj/routeprofiles` | GPL-3.0 |

---

## Android / JVM Libraries

| Library | Artifact | License |
| --- | --- | --- |
| AndroidX (`core`, `appcompat`, `activity`, `fragment`, `recyclerview`, `preference`, `browser`, `work`, `room`) | `androidx.*` | Apache-2.0 |
| Material Components for Android | `com.google.android.material:material` | Apache-2.0 |
| Kotlin Standard Library & Coroutines | `org.jetbrains.kotlin*` / `kotlinx-coroutines-android` | Apache-2.0 |
| OkHttp | `com.squareup.okhttp3:okhttp` | Apache-2.0 |
| Gson | `com.google.code.gson:gson` | Apache-2.0 |
| SnakeYAML | `org.yaml:snakeyaml` | Apache-2.0 |
| ZXing Lite | `com.github.jenly1314:zxing-lite` | Apache-2.0 |
| Rosemoe Sora Editor | `io.github.rosemoe:editor` | LGPL-2.1 |
| Material About Library | `com.github.daniel-stoneuk:material-about-library` | Apache-2.0 |
| ProcessPhoenix | `com.jakewharton:process-phoenix` | Apache-2.0 |
| RecyclerView-FastScroll | `com.simplecityapps:recyclerview-fastscroll` | Apache-2.0 |
| Core Library Desugaring | `com.android.tools:desugar_jdk_libs` | GPL-2.0 with Classpath Exception |
| JUnit 4 | `junit:junit` | EPL-1.0 |

---

## Branding, Icons & Assets

- **Renown Application Logo (`branding/renown_logo_master.png` and derived launcher/adaptive/splash/about/banner icons)**: Derived strictly from the user-supplied monochrome troll-and-crown circular reference artwork. **No ownership or exclusive licensing rights are claimed over third-party meme artwork or upstream Throne crown trademarks.** See [docs/BRANDING_AND_LICENSING.md](docs/BRANDING_AND_LICENSING.md) for full provenance, SHA-256 checksum, technical adaptations, and unresolved asset permission notices prior to public redistribution.
- **Desktop Menu & Material Vector UI Icons**: Lucide-inspired vector paths and Google Material Icons (ISC / Apache-2.0).
- **Theme Palettes**: Color values inspired by QDarkStyleSheet (MIT) and Throne Desktop's `ThemeManager.cpp` (GPL-3.0).

---

## Corresponding Source Offer (GPL-3.0 Section 6)

Full corresponding source code, build scripts, and pinned upstream commit references (`nb4a.properties`) for every distributed Renown APK binary are publicly available at `https://github.com/lvlahti/Renown`.
