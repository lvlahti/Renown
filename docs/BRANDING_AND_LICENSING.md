# Renown logo and branding

The project owner supplied the green Android crown artwork used as Renown’s official logo. The original 1254 × 1254 PNG is stored at `branding/renown_logo_master.png`. Its SHA-256 is `065156236bf2efc34181994d60bb59038b65945f099de28d0776e957d5128ef4`.

Run `python tools/generate_branding_assets.py` with Pillow 10.1 or later to regenerate the PNG assets. The generator preserves the green artwork for the launcher, splash, About screen, TV banner, and README. It derives an alpha mask for the Android 13 themed icon. Renown uses a simplified white crown silhouette in notification and Quick Settings surfaces where Android supplies the tint.

Android 26 and later use adaptive launcher resources with a white background, a centered foreground, and a monochrome layer for Android 13 and later. Earlier Android versions use density-specific square and round launcher icons.

For upstream license and attribution details, see [Third-party notices](../THIRD_PARTY_NOTICES.md).
