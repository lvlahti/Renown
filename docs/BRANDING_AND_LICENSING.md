# Renown Branding, Logo Provenance & Asset Permissions

## Master Artwork

- **Master file**: `branding/renown_logo_master.png`
- **SHA-256**: `06111cfbbe14477efdba88c812436f5794a1f40ddf3fac064b5d17f276bb9bb8`
- **Format**: 1024 × 1024 monochrome black-and-white circular artwork supplied directly by the project owner.
- **Visual description**: Black-and-white troll/meme-style face enclosed in a thick circular black outline, with the distinctive geometric Throne crown positioned on the forehead.

## Technical Android Adaptations

All derived application icons are generated deterministically from `branding/renown_logo_master.png` via `tools/generate_branding_assets.py` without altering the facial expression, geometric crown, circular outline, or monochrome palette:

| Asset | Path | Purpose |
|---|---|---|
| Adaptive launcher icon | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` & `ic_launcher_round.xml` | Standard & round adaptive icons (API 26+) |
| Adaptive foreground | `app/src/main/res/drawable-nodpi/ic_renown_logo_foreground.png` | 432×432 artwork scaled to 60% diameter inside the 66dp/108dp Android adaptive safe zone |
| Adaptive background | `app/src/main/res/drawable/ic_renown_background.xml` | Pure white (`#FFFFFF`) monochrome fill |
| Monochrome themed icon | `app/src/main/res/drawable-nodpi/ic_renown_logo_monochrome.png` | Android 13+ Material You themed icon extracted from the exact black ink strokes |
| Legacy launcher icons | `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher{,_round}.png` | 48, 72, 96, 144, and 192 px legacy density icons |
| Splash screen | `app/src/main/res/drawable{,-night}/launch_screen_renown.xml` + `drawable-nodpi/ic_renown_logo_splash.png` | Light (`#FFFFFF`) and dark (`#19232D`) launch screens |
| About page logo | `app/src/main/res/drawable-nodpi/ic_renown_logo_about.png` | 256×256 About header icon |
| Notification & QS tile | `app/src/main/res/drawable/ic_renown_tile.xml` | Simplified 24dp white monochrome silhouette for Android status bar and Quick Settings |
| TV banner | `app/src/main/res/drawable-xhdpi/tv_banner.png` | 320×180 monochrome Android TV banner |
| README / Release logo | `docs/assets/renown-logo.png` | 256×256 repository and release branding |

## Provenance, Copyright & Trademark Notice (Action Required Before Wide Public Distribution)

> [!WARNING]
> **Unresolved Third-Party Artwork & Trademark Considerations**
>
> The Renown project does **not** claim original authorship, exclusive copyright, or trademark ownership over either visual motif incorporated into `branding/renown_logo_master.png`:
>
> 1. **Meme facial motif ("Me Gusta" / Rage Comic style)**: Originally created in 2010 by Matt Oswald and widely circulated as an internet meme. Its licensing status for commercial or app-store distribution is not formally granted under an open-source license.
> 2. **Geometric crown motif**: Resembles the geometric crown mark associated with the upstream **Throne** project (`throneproj/Throne`). Renown is an independent, community-maintained GPL-3.0 derivative and is **not** affiliated with, endorsed by, or officially sponsored by the Throne project.
>
> **Recommendation prior to public app-store (Google Play / F-Droid) or broad public distribution**: Verify permissions or obtain explicit clearance for any third-party artwork/trademark elements, or substitute a fully original artwork whose copyright and license are explicitly documented under a compatible open license.
>
> The application source code itself remains licensed under **GNU General Public License v3.0 (GPL-3.0)** in accordance with upstream ThroneForAndroid / SagerNet requirements.
