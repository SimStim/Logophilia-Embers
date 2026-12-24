# App access and reviewer notes

## App access declaration in Play Console

- **All functionality is not available without special access** — Embers
  requires the user's own Amazon KDP account to sign in and download reports.
- Select the restricted-access option and provide reviewer credentials or
  instructions in Play Console. Never commit a real Amazon password, one-time
  code or session cookie to this repository. Suggested placeholders for Play
  Console:
  - Reviewer KDP account email: `⟨reviewer KDP account email⟩`
  - Password: `⟨reviewer KDP account password⟩`
- If a full KDP account cannot be supplied, state that in Play Console and use
  the instructions below to explain the sign-in requirement.

## Reviewer instructions

> Logophilia Embers is an offline-first KDP sales dashboard. It has no Embers
> account or demo mode; it needs an Amazon KDP publisher account and a
> validated unmetered connection (normally Wi-Fi) for syncing.
>
> 1. Launch the app. Tap **Connect KDP**. Amazon's own sign-in page opens in an
>    embedded WebView; enter the supplied reviewer KDP account credentials
>    there. Complete any Amazon one-time code or challenge on Amazon's own
>    page. Embers never reads or stores the password.
> 2. After Amazon returns to the KDP Reports page and the session is accepted,
>    the app opens on Day/Month/Log with local data. Tap the top-bar sync
>    control (circular arrows) to open the **Sync** page, then tap **Sync now**
>    while connected to validated Wi-Fi. The first sync can take several
>    minutes while it downloads reports, royalty estimates, Bestseller ranks
>    and covers. Progress, result, cooldown and any partially updated
>    categories are shown on the Sync page.
> 3. Browse **Day**, **Month**, **Ever** and **Log** using the bottom bar.
>    Month and Ever each have a Detail/Visual switch. In Visual, cards have a
>    grabber for reordering; charts support tap/drag popovers; tapping a cover
>    opens the full-screen viewer.
> 4. Open **Settings** (gear in the top bar) to choose System, Light, Dark,
>    Phosphor P3, Phosphor P31, C=64 (Commodore 64) or ZX Spectrum; change the
>    startup view; or toggle **Sync on app start** (off by default). A tap on
>    the Logophilia wordmark in the top bar opens **About**.
> 5. **Disconnect** on the Sync page clears the Amazon session while keeping
>    local sales history. Holding the top-bar wordmark for five seconds opens
>    the hidden **Reset app** confirmation.
>
> Syncing is deliberately refused on metered connections; use Wi-Fi or a
> validated unmetered network. The app has no background workers; if **Sync on
> app start** is off, nothing syncs until **Sync now** is tapped. Embers is
> independent and is not affiliated with, endorsed by or supported by Amazon.

## Notes for store review

- Free app; no ads, no in-app purchases.
- Declared permissions are only `INTERNET` and `ACCESS_NETWORK_STATE`; no
  sensitive runtime permissions are requested.
- The developer collects no user data and operates no developer server. KDP
  data, source files and covers are stored locally in private app storage with
  Android backup disabled.
- The only credential kept on device is Amazon's post-login session cookie
  header, encrypted with a device-bound Android Keystore key. The Amazon
  password is never seen or stored by the app.
- The embedded WebView is only for Amazon's own KDP sign-in chain; Embers is
  not a general-purpose browser.
- Requires Android 10 (API 29) or newer.
