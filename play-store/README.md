# Play Store submission materials — Logophilia Embers 0.0.10

This folder collects the assets needed to prepare a Google Play listing for
**Logophilia Embers** (`eu.logophilia.embers`), version **0.0.10 (versionCode
10)**. Everything here is based on Embers' own code and documentation and on
screen captures of the running app on the API 29 emulator.

## Contents

| Path | Purpose |
|---|---|
| `store-listing.md` | App identity, short/full description options, release notes and screenshot captions |
| `privacy-policy.md` | Draft privacy policy to publish at a public HTTPS URL (required by Play) |
| `data-safety.md` | Suggested answers and rationale for the Play Console Data safety form |
| `content-rating.md` | Suggested IARC content-rating answers and audience notes |
| `app-access-reviewer-notes.md` | App-access declaration and reviewer instructions (Amazon KDP sign-in is required) |
| `submission-checklist.md` | Ordered Play Console checklist, including the AAB path and technical checks |
| `graphics/app-icon-512.png` | 512×512 32-bit RGBA app icon (Rhodamine Red background, black Logophilia wordmark) |
| `graphics/feature-graphic-1024x500.png` | 1024×500 24-bit RGB feature graphic (Pearled Ivory, Embers palette and fonts) |
| `screenshots/phone-*.png` | 18 phone screenshots, 1080×1920 (9:16) RGB PNG: 3 views × 6 themes |

## Choosing screenshots

The 18 screenshots cover the six selectable look-and-feel themes, with three
views each:

- **Standard themes:** Light and Dark — Settings, Month/Visual, Log
- **CRT/retro themes:** Phosphor P3, Phosphor P31, Commodore 64 and ZX Spectrum
  — Settings, Month/Visual, Log

Play accepts at most **8 phone screenshots** for the listing. The four standard
screenshots form a safe base, and you can pick retro candidates from the
remaining files. The retro set shows the monochrome phosphor covers with
scanlines and the exact-palette covers in Commodore 64 and ZX Spectrum. The
Settings captures show the selected theme and the compact Startup controls;
the Log captures show the palette-filtered cover thumbnails and order/KENP
chips.

The screenshots were captured directly from the running emulator app with its
locally seeded data. Review them for any figures or titles you do not want to
show publicly before uploading.

## Before submitting

- Replace every `⟨placeholder⟩` in the text files (support email, website URL,
  privacy-policy URL, and any reviewer test-account credentials entered in Play
  Console). Never commit a real Amazon password or session data.
- Choose one short description, one full description and one release-notes
  option from `store-listing.md`; character counts are checked against Play's
  limits.
- Review the declarations in `data-safety.md`, `content-rating.md` and
  `app-access-reviewer-notes.md`; they describe Embers' actual behaviour, but
  the developer is responsible for the final Play Console answers.
- Upload the **Play AAB**, not the website APK:
  `Logophilia.eu/Apps/LogophiliaEmbers-0.0.10.aab`
  (`/home/Ed/Nextcloud-Logophilia/Logophilia.eu/Apps/LogophiliaEmbers-0.0.10.aab`).
- Embers is an independent app and is not affiliated with, endorsed by or
  supported by Amazon. It requires the user's own Amazon KDP account and a
  validated unmetered connection for syncing.
- The app icon uses Embers' launcher identity (Rhodamine Red with black
  wordmark). The feature graphic uses Embers' Pearled Ivory/cobalt/Rich Gold
  palette and the app's bundled Comfortaa and EB Garamond typefaces.

## Asset specifications checked

- **App icon:** 512×512 PNG, 32-bit RGBA, opaque background.
- **Feature graphic:** 1024×500 PNG, 24-bit RGB, no alpha.
- **Phone screenshots:** 1080×1920 PNG, 24-bit RGB, no alpha; 18 candidates
  (Play allows 2–8 per device type).
