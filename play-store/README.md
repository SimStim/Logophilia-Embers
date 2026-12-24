# Play Store submission materials — Logophilia Embers 0.1.0

This folder collects the assets needed to prepare a Google Play listing for
**Logophilia Embers** (`eu.logophilia.embers`), version **0.1.0 (versionCode
11)**. Everything here is based on Embers' own code and documentation and on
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
| `graphics/app-icon-512.png` | 512×512 32-bit RGBA app icon (Ultimate Gray background, Rhodamine Red Logophilia wordmark) |
| `graphics/feature-graphic-1024x500.png` | 1024×500 24-bit RGB feature graphic (Pearled Ivory, Embers palette and fonts) |
| `screenshots/features/phone-*.png` | 11 Dark-theme feature screenshots, 1080×1920 (9:16) RGB PNG, with designed frames |
| `screenshots/themes/phone-*.png` | 18 theme-showcase screenshots (3 views × 6 themes), 1080×1920 (9:16) RGB PNG, with designed frames |

## Screenshot design

All 29 screenshots are composed in the feature graphic's Pearled Ivory, deep
cobalt and copper palette with the app's bundled Comfortaa and EB Garamond
typefaces. Each has a brand eyebrow, a palette-matched view or theme pill, a
headline and a one-line description above the app screen, which sits inside a
rounded cobalt device frame with a soft shadow. The design is deliberately the
same across the series so the app content stays readable.

## Choosing screenshots

Play accepts at most **8 phone screenshots** for the listing. There are two
series to choose from:

- **`screenshots/features/` — 11 captures in Dark mode.** The first eight are a
  complete feature tour in one theme: Day, Month/Detail, Month/Visual,
  Ever/Detail, Ever/Visual, Log, Sync and Settings. Using Dark for the whole
  series makes the different views easy to compare. Three extra candidates
  cover the projected Month table, Month/Visual's Book trends and marketplace
  pie, and the Log legend popover.
- **`screenshots/themes/` — 18 captures covering the six concrete themes.**
  Each of Light, Dark, Phosphor P3, Phosphor P31, C=64 (Commodore 64) and ZX
  Spectrum has Settings, Month/Visual and Log captures with a matching theme
  pill. The Settings captures show the selected theme, the current **C=64**
  label and the compact Startup controls. The retro captures show monochrome
  phosphor covers with scanlines and exact-palette covers in C=64 and ZX
  Spectrum.

A natural listing is the eight `features/` captures, optionally swapping in
theme candidates to show the retro look and feel.

The screenshots were captured fresh from the running API 29 emulator app with
its locally seeded data. Review them for any figures or titles you do not want
to show publicly before uploading.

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
- Reviewer access uses the hidden demonstration loader (hold **Connect KDP**
  on the Sync page for five seconds), which downloads the demo data from
  `logophilia.eu` over an unmetered connection as described in
  `app-access-reviewer-notes.md`; no reviewer KDP credentials are needed.
- Upload the **Play AAB**, not the website APK:
  `Logophilia.eu/Apps/LogophiliaEmbers-0.1.0.aab`
  (`/home/Ed/Nextcloud-Logophilia/Logophilia.eu/Apps/LogophiliaEmbers-0.1.0.aab`).
- Embers is an independent app and is not affiliated with, endorsed by or
  supported by Amazon. It requires the user's own Amazon KDP account and a
  validated unmetered connection for syncing.
- The app icon uses Embers' launcher identity (Ultimate Gray with the
  Rhodamine Red wordmark, matching the splash palette). The feature graphic
  uses Embers' Pearled Ivory/cobalt/Rich Gold palette and the app's bundled
  Comfortaa and EB Garamond typefaces.

## Asset specifications checked

- **App icon:** 512×512 PNG, 32-bit RGBA, opaque background.
- **Feature graphic:** 1024×500 PNG, 24-bit RGB, no alpha.
- **Phone screenshots:** 1080×1920 PNG, 24-bit RGB, no alpha; 29 candidates
  (11 Dark-theme feature captures + 18 theme captures; Play allows 2–8 per
  device type).
