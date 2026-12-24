# Play Console — Data safety answers

These answers describe Logophilia Embers 0.1.0 (`eu.logophilia.embers`,
versionCode 11). Review them in Play Console before submitting; the developer
is responsible for the final declaration.

## Summary

- **Does your app collect or share any of the required user data types?**
  **No.** The developer does not receive or store any user data. Embers
  processes the user's own KDP reports locally and normally talks only to
  Amazon hosts using the user's own Amazon session. The hidden demonstration
  loader may download a static demo file from `logophilia.eu`; it sends no user
  data or cookies.
- **Is all of the user data collected by your app encrypted in transit?**
  **Yes.** Network requests use HTTPS to Amazon hosts (KDP, Author Central,
  Amazon image CDN and Amazon-returned presigned S3 URLs) and, only when the
  hidden demo loader is used, to the static file at `logophilia.eu`.
- **Do you provide a way for users to request that their data is deleted?**
  **Not applicable / no developer-held data.** Uninstalling the app removes
  local app data; the hidden **Reset app** action clears the local database,
  source archive, covers, settings and Amazon session; **Disconnect** clears
  the Amazon session and WebView cookies while keeping local sales data. There
  is no Embers account or developer server profile to delete.
- **Has your app been independently validated against a global security
  standard?** **No.**
- **Ads:** Does the app contain ads? **No.**
- **App access:** Live sync requires the user's own Amazon KDP account; the
  hidden demonstration loader allows review without credentials. See
  `app-access-reviewer-notes.md`.

## Data types

Leave every "collected" and "shared" data-type checkbox **off**:

- **Location:** no. Embers does not request or use location.
- **Personal info** (name, email, address, phone, etc.): no. Amazon sign-in is
  completed on Amazon's own WebView page; Embers does not read or store the
  account email, password or other profile fields.
- **Financial info:** no. The app displays the publisher's own KDP sales and
  royalty reports on-device; it does not connect to bank accounts, make
  payments or send financial data to the developer.
- **Health and fitness:** no.
- **Messages:** no.
- **Photos and videos:** no. Covers are downloaded from Amazon's image CDN into
  private app storage; the app does not access the user's gallery.
- **Audio files:** no.
- **Files and docs:** no. The app downloads the user's own KDP report workbooks
  and JSON into private app storage; it does not scan, upload or share the
  user's files.
- **Calendar:** no.
- **Contacts:** no.
- **App activity** (app interactions, search history, etc.): no.
- **Web browsing history:** no. The embedded WebView is used only for Amazon's
  KDP sign-in flow; the developer does not collect browsing history.
- **App info and performance** (crash logs, diagnostics): no. There is no
  crash-reporting or analytics SDK.
- **Device or other IDs:** no. Embers uses no advertising ID or analytics ID.

## Permissions and on-device storage

- Declared permissions: `INTERNET` and `ACCESS_NETWORK_STATE` only.
- No location, camera, microphone, contacts, calendar, SMS/call-log, media or
  advertising-ID permissions are declared.
- `ConnectivityManager` is used only to check whether the current network is
  validated and unmetered before a sync.
- Amazon session cookie headers are stored in private SharedPreferences,
  encrypted with a device-bound Android Keystore key.
- Sales data, archived KDP source files, covers and preferences are stored in
  private app storage. `android:allowBackup="false"` keeps Embers out of
  Android cloud backup.

## Network detail

Embers normally contacts only Amazon services; the hidden demo loader adds one
static asset host:

- `www.amazon.com`, `kdp.amazon.com`, `kdpreports.amazon.com` — embedded
  Amazon sign-in redirect chain;
- `kdpreports.amazon.com` — KDP reports, royalty JSON and order-workbook
  download requests;
- `author.amazon.com` — title metadata and historical Bestseller ranks;
- `m.media-amazon.com` — cover images by ASIN, sent without cookies;
- the Amazon-returned S3 URL — order workbook download, sent without cookies;
- `logophilia.eu` — static demonstration dataset download only when the hidden
  demo loader is triggered, sent without cookies or user data.

There is no Logophilia developer API, no analytics endpoint and no crash-report
upload. Requests to KDP and Author Central use the user's own Amazon session
cookies for the relevant host only; the S3, cover and demo-download requests
carry no cookies.

## Hosting/server logs

Amazon and its hosting providers may process standard technical request data
(such as IP address, request time and HTTP headers) to provide KDP Reports and
related services. That is governed by Amazon's own privacy policy and terms.
Cloudflare, which hosts the static demo file on `logophilia.eu`, may similarly
process technical request data for that download. Embers itself does not
operate a server that receives user data.
