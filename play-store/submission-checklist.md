# Play Console submission checklist — Logophilia Embers 0.1.0

## Artifact

- **Upload this file:** `Logophilia.eu/Apps/LogophiliaEmbers-0.1.0.aab`
  (`/home/Ed/Nextcloud-Logophilia/Logophilia.eu/Apps/LogophiliaEmbers-0.1.0.aab`)
- Package: `eu.logophilia.embers`; versionName `0.1.0`; versionCode `11`.
- Signing: the AAB is signed with the release/upload key from the ignored
  `keystore.properties` (`CN=Embers Release, OU=Mobile, O=Logophilia, C=DE`).
  Play App Signing manages the installed app signing key. If the Play app
  signing certificate differs from the sideloaded APK certificate, moving
  between the website APK and Play requires an uninstall and reinstall, which
  deletes local sales data.
- Technical gates checked:
  - `minSdk 29` (Android 10), `targetSdk 37`.
  - Manifest declares only `INTERNET` and `ACCESS_NETWORK_STATE`;
    `android:allowBackup="false"`.
  - No native `.so` libraries are packaged; the release APK passes the 16 KB
    zipalign check (`zipalign -c -P 16 -v 4`).
  - Unit tests, lint and release builds passed for 0.1.0 (see
    `ARCHITECTURE.md` release entry).

## Play Console — App content

Complete each section:

- [ ] **Privacy policy:** host `privacy-policy.md` at a public HTTPS URL; paste
  the URL and replace `⟨placeholders⟩`.
- [ ] **App access:** select restricted access (live sync needs the reviewer's
  own KDP account); paste the hidden demo-loader reviewer instructions from
  `app-access-reviewer-notes.md` in Play Console (no reviewer credentials are
  needed; never commit real credentials).
- [ ] **Ads:** No ads.
- [ ] **Content rating:** complete the IARC questionnaire using
  `content-rating.md` and apply the resulting rating.
- [ ] **Target audience and content:** choose a business/adult audience, not
  Families; confirm the app is not designed for children.
- [ ] **Data safety:** use `data-safety.md` (no developer collection or
  sharing; data encrypted in transit; no developer-held account to delete).
- [ ] **Government app:** No.
- [ ] **Financial features / Health / VPN / other declarations:** No (see
  `content-rating.md`).
- [ ] **News app / COVID / other declarations:** not applicable.

## Play Console — Store listing

- [ ] **App name:** `Logophilia Embers`.
- [ ] **Short description:** choose one of the six options (≤80 chars) in
  `store-listing.md`.
- [ ] **Full description:** choose one of the three options (≤4000 chars) in
  `store-listing.md`.
- [ ] **App icon:** upload `graphics/app-icon-512.png` (512×512, 32-bit
  RGBA, Ultimate Gray background with the Rhodamine Red wordmark).
- [ ] **Feature graphic:** upload `graphics/feature-graphic-1024x500.png`
  (1024×500, 24-bit RGB).
- [ ] **Phone screenshots:** choose up to 8 from `screenshots/`. The
  `features/` folder has a complete eight-shot Dark feature tour (Day,
  Month/Detail, Month/Visual, Ever/Detail, Ever/Visual, Log, Sync, Settings)
  plus three detail candidates; `themes/` has Settings, Month/Visual and Log
  for each of six themes. Review the seeded emulator data shown in the
  captures before publishing.
- [ ] **Category:** Business (alternative: Productivity).
- [ ] **Contact details:** replace `⟨support email address⟩` and
  `⟨website URL⟩`.
- [ ] **Release notes / What's new:** choose one of the two options in
  `store-listing.md` (≤500 chars).
- [ ] **English (default) language:** fill all required fields above.

## Testing and rollout

- [ ] Create or choose an internal testing track; upload the AAB there first.
- [ ] Check Play Console pre-launch report and policy status.
- [ ] Install the Play-signed build on a device with validated Wi-Fi/unmetered
  access and an Amazon KDP account; verify Amazon sign-in, Sync now, Day,
  Month Detail/Visual, Ever Detail/Visual, Log covers, all seven theme choices,
  Settings persistence, About and Disconnect.
- [ ] Verify the hidden demo loader: hold **Connect KDP** for five seconds,
  confirm the warning, check the download/import over Wi-Fi and cover fetch,
  then run **Reset app** and verify the data and sign-in are cleared.
- [ ] Verify the release upgrade path; if moving from the website APK to a
  differently signed Play build, remember data must be exported/backed up
  first because reinstall deletes local app data.
- [ ] Promote to testing or production and verify the listing renders the
  chosen screenshots, icon and feature graphic.

## Known notes

- Embers requires the user's own Amazon KDP account and a validated unmetered
  connection for syncing. It is free, has no ads/IAP, and is independent — not
  affiliated with, endorsed by or supported by Amazon.
- KDP figures are Amazon's own estimates; the app cannot change the KDP
  account or place orders.
- The screenshots were captured fresh from the API 29 emulator with its
  locally seeded data (Settings shows the current **C=64** label). Confirm that
  no figure or title needs removing before public upload.
