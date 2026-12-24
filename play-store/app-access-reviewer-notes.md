# App access and reviewer notes

## App access declaration in Play Console

- **Some functionality is restricted** — live KDP sync requires the user's own
  Amazon KDP account and a validated unmetered connection. The app's dashboard
  views can be reviewed without credentials using the hidden demonstration
  loader described below.
- Select the restricted-access option and paste the reviewer instructions
  below into Play Console. Do not commit a real Amazon password, one-time code
  or session cookie to this repository; no reviewer KDP credentials are needed
  for the demonstration data.

## Reviewer instructions

> Logophilia Embers is an offline-first KDP sales dashboard. It has no Embers
> account of its own, and live sync requires the user's own Amazon KDP
> publisher account and a validated unmetered connection. To review the app
> without credentials, load the demonstration dataset over an unmetered
> connection:
>
> 1. Launch the app. Tap the top-bar sync control (the circular arrows icon)
>    to open the **Sync** page.
> 2. Press and hold **Connect KDP** for five seconds. A confirmation modal
>    explains that existing local data will be replaced. Tap **Load demo
>    data**. The app downloads the demonstration dataset from
>    `logophilia.eu` (Cloudflare Pages) and book covers from Amazon's public
>    image CDN; an unmetered connection is required. No Amazon sign-in is used.
>    It also adds three demonstration days ending today. If the download fails,
>    existing local data is left untouched.
> 3. Browse **Day**, **Month**, **Ever** and **Log** using the bottom bar.
>    Month and Ever each have a Detail/Visual switch. In Visual, cards have a
>    grabber for reordering; charts support tap/drag popovers; tapping a cover
>    opens the full-screen viewer.
> 4. Open **Settings** (gear in the top bar) to choose System, Light, Dark,
>    Phosphor P3, Phosphor P31, C=64 (Commodore 64) or ZX Spectrum; change the
>    startup view; or toggle **Sync on app start** (off by default). A tap on
>    the Logophilia wordmark in the top bar opens **About**.
> 5. To clear the demonstration data, hold the top-bar wordmark for five
>    seconds and confirm **Reset app**. **Disconnect** on the Sync page clears
>    only an Amazon session. A short tap on **Connect KDP** opens Amazon's real
>    sign-in page; live sync cannot be tested without a KDP account and the
>    demonstration data does not create or fake an Amazon session.
>
> The **Load demo data** action permanently wipes all local data on the
> device. Do not use it on an install with data you want to keep, and fully
> reset the app before connecting a real KDP account to avoid mixing local
> data. Normal sync behavior is unchanged.

## Notes for store review

- Free app; no ads, no in-app purchases.
- The demonstration data requires no Amazon login; it is downloaded from the
  static file `https://logophilia.eu/files/embers-demo.bin` and contains a
  snapshot of a real account's reports with three extra demonstration days for
  the current date. Book covers are downloaded from Amazon's public image CDN
  without cookies. Both downloads require an unmetered connection and send no
  user data or cookies.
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
