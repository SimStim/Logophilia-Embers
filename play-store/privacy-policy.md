# Privacy Policy — Logophilia Embers

**Effective date:** 22 December 2026

**App:** Logophilia Embers (`eu.logophilia.embers`)  
**Developer:** Eduard Pech / Logophilia  
**Contact:** `⟨support email address⟩`  
**Website:** `⟨https://logophilia.eu or app page URL⟩`

> Publishing note: replace the placeholder contact and website, then host this
> document at a publicly accessible HTTPS URL and enter that URL in Play Console.
> This is a draft based on the app's actual behaviour, not legal advice.

## In short

Logophilia Embers is a local KDP sales dashboard. It has no Embers account, no
cloud service and no telemetry, and the developer does not collect, sell or
share your personal information. Embers connects directly to Amazon using your
own KDP session so it can download your reports, Bestseller ranks and cover
images onto your device. Your sales database, source files and cached covers
stay in Embers' private app storage.

Logophilia Embers is an independent app. It is not affiliated with, endorsed by
or supported by Amazon.

## Signing in to Amazon

- Embers opens Amazon's own sign-in page in an embedded WebView at
  `https://kdpreports.amazon.com/reports/orders`. You type your Amazon password
  and any one-time code or challenge directly into Amazon's page.
- Embers does not read, log, store or transmit your Amazon password, email
  address, username or one-time codes.
- After Amazon redirects back to the KDP Reports page, Embers reads the Amazon
  session cookies that Amazon itself set for the Amazon hosts involved in the
  sign-in chain. Those cookie headers are stored **on your device** in private
  SharedPreferences, encrypted with a key held by the Android Keystore.
- Embers keeps the session only to make requests to Amazon's own KDP and
  Author Central hosts on your behalf. It does not send the session to the
  developer or to any non-Amazon server, and it strips cookies from report
  download (S3) and cover-image requests.
- **Disconnect** in Embers deletes the stored Amazon session and clears the
  WebView cookies. It deliberately leaves your local sales history in place.
  The hidden **Reset app** action clears the session, local sales database,
  source archive, cached covers and settings from the device.

## Information sent over the network

Embers normally makes network requests only to Amazon services. If you
trigger the hidden demonstration loader, it also downloads a static
demonstration dataset from `logophilia.eu` (hosted on Cloudflare Pages) with
no cookies and without sending any of your data:

- `www.amazon.com`, `kdp.amazon.com` and `kdpreports.amazon.com` during the
  embedded Amazon sign-in flow;
- `kdpreports.amazon.com` for your KDP reports and royalty data;
- `author.amazon.com` for title metadata and historical Bestseller ranks;
- `m.media-amazon.com` for cover images by ASIN, with no cookies;
- the Amazon-returned S3 URL for downloading a report workbook, with no
  cookies;
- `logophilia.eu` for the static demonstration dataset, only when the hidden
  demo loader is used and over an unmetered connection.

Requests to KDP and Author Central carry only the session cookie headers for
the host being called and standard HTTP headers needed by the service. Reports,
royalty JSON, cover files and the demonstration dataset are downloaded over
HTTPS. The app does not send your data to a Logophilia API or to any
developer-operated server.

As with any internet service, Amazon and its hosting providers may process
technical request information such as your IP address, request time and HTTP
headers to provide the service and protect their systems. That processing is
governed by Amazon's own privacy policy and terms, not by this policy. Cloudflare
may similarly process technical request information when the static demo file
is downloaded from `logophilia.eu`.

## Data stored on your device

- A private Room database containing the KDP sales, orders, KENP pages,
  royalties, title estimates, marketplace totals, Bestseller ranks and
  sync/consolidation state that Embers retrieves for you.
- The source files Embers downloads from Amazon — daily and monthly workbooks
  and royalty JSON — kept verbatim in the app's private files directory so the
  local database can be rebuilt without downloading history again.
- Cover images cached from Amazon's image CDN, plus their last-check metadata.
- The encrypted Amazon session cookie headers described above.
- Local preferences: theme choice, startup view, visual card orders, sync
  cooldown/invalidation timestamps and whether **Sync on app start** is on.

Android cloud backup is disabled for Embers (`android:allowBackup="false"`), so
this app data is not copied to a Google cloud backup. Uninstalling the app
removes its private storage and preferences from your device.

## Analytics, advertising and third parties

- There is no advertising, no in-app purchasing and no third-party analytics or
  crash-reporting SDK in Embers.
- Embers does not use an advertising identifier or build a usage profile.
- The developer does not receive your sales data, Amazon credentials or
  reading/sync activity.
- Embers does not sell or share personal information. Amazon's handling of
  your KDP account is governed by your own agreement with Amazon.

## Children

Embers is a business reporting tool for KDP publishers and is not directed at
children. It does not knowingly collect personal information from anyone,
including children, and has no social or user-generated-content features.

## Changes and contact

If this policy changes, the updated version will be published at the same
public URL with a new effective date. Questions about this policy can be sent
to `⟨support email address⟩`.
