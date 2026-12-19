# Logophilia Embers — Amazon sign-in and session lifecycle

> **Authority:** the current user instruction outranks this document, and the
> code and tests outrank it for current behaviour. If this text and the code
> disagree, the code is right and this text is stale. See `AGENTS.md`.

This document describes, end to end, how Logophilia Embers signs in to Amazon,
what it stores, how it uses the session, what happens when Amazon ends it, and
why the app behaves the way it does. It is written to be read on its own: the
login notes scattered through `ARCHITECTURE.md` (§2.1, §2.9, §2.10, §6, §13, Appendix B)
and `README.md` are consolidated here, with the code paths that implement them.

It has two audiences:

- **Maintainers**, who need to change or debug the login without rediscovering
  Amazon's redirect chain and cookie behaviour.
- **Amazon**, if the app is ever offered to other publishers, as a plain
  description of what the app does and does not do with an Amazon account.

Logophilia Embers is an independent, sideloaded reader for a publisher's own KDP
reports. It is not affiliated with, endorsed by, or supported by Amazon.

---

## Contents

1. [One-page summary](#1-one-page-summary)
2. [Scope and boundaries](#2-scope-and-boundaries)
3. [The Amazon hosts and the sign-in chain](#3-the-amazon-hosts-and-the-sign-in-chain)
4. [The cookies](#4-the-cookies)
5. [What "signed in" means](#5-what-signed-in-means)
6. [The login cycle, step by step](#6-the-login-cycle-step-by-step)
7. [Storage at rest](#7-storage-at-rest)
8. [Using the session after login](#8-using-the-session-after-login)
9. [Session refresh and cookie rotation](#9-session-refresh-and-cookie-rotation)
10. [Expiry, failure taxonomy and UI behaviour](#10-expiry-failure-taxonomy-and-ui-behaviour)
11. [WebView and OkHttp: one session, two clients](#11-webview-and-okhttp-one-session-two-clients)
12. [Security and privacy analysis](#12-security-and-privacy-analysis)
13. [Evidence: the 15 December 2026 capture](#13-evidence-the-15-december-2026-capture)
14. [Why the reconnect needed only a password](#14-why-the-reconnect-needed-only-a-password)
15. [How long a session lasts](#15-how-long-a-session-lasts)
16. [Troubleshooting a login or a reconnect](#16-troubleshooting-a-login-or-a-reconnect)
17. [Design history](#17-design-history)
18. [Deliberately rejected approaches](#18-deliberately-rejected-approaches)
19. [Known limitations and candidate improvements](#19-known-limitations-and-candidate-improvements)
20. [Notes for an Amazon review](#20-notes-for-an-amazon-review)
21. [Code map and tests](#21-code-map-and-tests)
22. [Appendix A — debug trace format](#appendix-a--debug-trace-format)
23. [Appendix B — glossary](#appendix-b--glossary)

---

## 1. One-page summary

1. The app opens Amazon's own sign-in page in an embedded `WebView`:
   `https://kdpreports.amazon.com/reports/orders`.
2. Amazon redirects through `www.amazon.com/ap/signin` (and sometimes `/ax/claim`)
   and back to `kdpreports.amazon.com/reports/...`.
3. The user types their Amazon password (and any OTP) **into Amazon's page**. The
   app does not access the fields, does not inject JavaScript, and does not
   autofill anything.
4. When the reports page loads, the app reads the `Cookie` headers that Amazon's
   own page has already set, for four Amazon hosts.
5. Before closing the login screen, it makes **one authenticated GET** to the
   royalties page. A real sign-in/challenge page is reported immediately, while
   the user can still retry in the same `WebView`; a transient page is not
   treated as an expiry.
6. It keeps those headers **per host**, encrypted with a device-bound Android
   Keystore key, in private `SharedPreferences`. No password, email or username
   is stored.
7. Every KDP and Author Central request sends only the header for the host being
   called. A network interceptor re-applies that rule on every redirect hop, and
   the presigned S3 download sends no cookies at all. If a report request is
   bounced through Amazon's `/ax/claim` hand-off, the app briefly uses the
   existing `WebView` jar to refresh the session automatically during the manual
   sync, then resumes the sync.
8. Amazon may rotate `session-token` and other cookies. The app merges
   `Set-Cookie` back into the same host's header, but only from authenticated
   Amazon responses, never from sign-in or challenge pages.
9. If Amazon really ends the session, the app **keeps** the stored cookies and
   the `WebView` cookie jar, and shows **Sign in again → Reconnect**. It does not
   wipe the credential. The reconnect state is persisted across process death
   and cleared by the next successful check.
10. Only **Disconnect** clears the encrypted headers and the `WebView` cookies.
11. A reconnect therefore often needs only the password: Amazon still recognises
    the device from `ubid-main`, `sst-main` and `sso-state-main`, so it prefills
    the email and can skip the OTP. This is Amazon's risk engine, not app code.

The design goal is not to make an Amazon session immortal. It is to stop the app
from turning a normal expiry, a transient HTML page, or a cookie rotation into a
full new-device login with password **and** OTP every launch.

---

## 2. Scope and boundaries

### What the app does

- Hosts Amazon's sign-in page in a `WebView` and reads the cookies Amazon sets.
- Stores those cookies encrypted, on the device only.
- Calls the same KDP Reports, royalties and Author Central endpoints the web UI
  calls, with the user's own session.
- Downloads the user's own order workbooks and royalty estimates.
- Reads public cover images from Amazon's image CDN by ASIN, with no cookies.
- Keeps every downloaded source file in the app's private files directory.

### What the app does not do

- It does not ask for, read, log, store or transmit the Amazon password.
- It does not read or store the account email or username.
- It does not inject JavaScript into Amazon's page, add a JavaScript bridge, or
  scrape the DOM.
- It does not automate sign-in, solve or bypass OTP/captcha, or replay a login.
- It does not create an Amazon account, change account settings, or place orders.
- It does not run background sync, polling, workers or a foreground service.
- It does not send data anywhere except Amazon's own hosts (and the S3 URL Amazon
  returns for the report the user requested).
- It has no analytics, crash reporting or telemetry.
- It does not share the session with another app, server or person.

### Runtime shape

- Android only, `minSdk 29`, `targetSdk 37`.
- Kotlin + Jetpack Compose + Room.
- One `WebView` for sign-in; OkHttp for API calls.
- Sync is manual by default (or the opt-in foreground **Sync on app start** run)
  and only over an unmetered connection. There is no background work.

---

## 3. The Amazon hosts and the sign-in chain

The app touches four Amazon hosts during sign-in and two afterwards:

| Host | Role | Used by |
|---|---|---|
| `www.amazon.com` | Amazon's central sign-in and SSO page (`/ap/signin`, `/ax/claim`) | `WebView` |
| `kdp.amazon.com` | KDP landing host in the redirect chain | `WebView` |
| `kdpreports.amazon.com` | KDP Reports: reports page, order reports, royalties JSON | `WebView` capture, OkHttp |
| `author.amazon.com` | Author Central: Sales Rank and title metadata | OkHttp |
| `m.media-amazon.com` | Cover images by ASIN | OkHttp, no cookies |
| Amazon-returned S3 host | Presigned workbook download | OkHttp, no cookies |

### The redirect chain

The `WebView` opens:

```
https://kdpreports.amazon.com/reports/orders
```

When there is no valid session, Amazon redirects through:

```
https://www.amazon.com/ap/signin
        │  (password, then possibly OTP / challenge)
        ▼
https://www.amazon.com/ax/claim        (sometimes)
        ▼
https://kdpreports.amazon.com/reports/orders
```

When the session is valid, the first URL lands directly on the reports page and
no sign-in is shown. The app treats the flow as complete when the `WebView`
reports a URL whose host is `kdpreports.amazon.com` and whose path starts with
`/reports`, **and** the captured KDP cookie header passes the authentication
check in §5.

Amazon can insert other hops (account picker, `ap/cvf`, `ap/mfa`, captcha). The
app does not care about the intermediate URLs; it only waits for the final
reports page.

### Why a `WebView` and not a password form

The Amazon password is only ever typed into Amazon's own page. That keeps the
app out of the credential path entirely:

- No password field exists in the app's UI.
- No password reaches app code, logs, preferences or the database.
- Amazon's own MFA, captcha, device trust and risk checks run unchanged.
- The app cannot accidentally replay a password later.

The trade-off is that the app depends on Amazon's page and redirect behaviour.
That dependency is documented here so a future change is diagnosable.

---

## 4. The cookies

The app stores one `Cookie` header **per host**, not one global string. A header
is a semicolon-separated list of `name=value` pairs, exactly as the `WebView`
returns it.

### Cookies observed on `kdpreports.amazon.com`

Captured live on 2026-12-15:

```
at-main
csm-hit
i18n-prefs
lc-main
sess-at-main
session-id
session-id-time
session-token
sid
sp-cdn
sso-state-main
sst-main
ubid-main
x-main
```

| Cookie | Observed role |
|---|---|
| `at-main`, `sess-at-main` | Authentication token. Either one, plus `session-id`, is the app's signed-in test. |
| `session-id` | The session identifier. Required by the signed-in test. |
| `session-id-time` | Session timestamp/expiry hint set by Amazon. |
| `session-token` | Rotating token. Amazon can replace it in `Set-Cookie`; the app must keep the newest value. |
| `x-main` | Account/identity hint used across Amazon properties. |
| `ubid-main` | Device/browser identifier. Part of Amazon's device trust. |
| `sst-main`, `sso-state-main` | SSO and trusted-device state. Important for a password-only reconnect. |
| `i18n-prefs`, `lc-main` | Locale and account locale preferences. |
| `sid` | Shopping session identifier. |
| `sp-cdn` | CDN/location hint. |
| `csm-hit` | Amazon internal metrics/telemetry cookie. Not authentication. |

The roles above are inferred from naming and observed behaviour, not from
Amazon documentation. Only `at-main`/`sess-at-main` + `session-id` is treated as
proof of a session; the rest are carried because Amazon expects them.

### Cookies observed on the other hosts

`www.amazon.com` additionally carried:

```
id_pk
id_pkel
rxc
```

These appear to be identity/device bookkeeping from the sign-in flow. They are
kept because they belong to the host that set them.

`author.amazon.com` started with the same `.amazon.com` set and later gained:

```
ac-aa
ac-aid
```

These are Author Central account/author identifiers. Under the old flat merge
they would have been written into the KDP header; with the host-aware store they
stay on `author.amazon.com`.

### Why per host, not one flat string

Amazon uses `.amazon.com` cookies across its properties, but each host also sets
its own bookkeeping cookies, and the same cookie name can appear on more than
one host. A single flat header keyed by cookie name has two failure modes:

- A response from `author.amazon.com` can overwrite `kdpreports.amazon.com`'s
  `session-id`, `session-token` or `at-main`.
- A sign-in or challenge page can reset or expire the authenticated values.

The host-aware store prevents both: a response only ever updates the header for
the host that sent it.

### What is *not* a full cookie jar

This is a **host-keyed header map**, not a full RFC 6265 cookie jar. It does not
yet evaluate `Domain`, `Path`, `Secure`, `SameSite` or per-cookie expiry. It
does:

- key by responding host;
- merge by cookie name within that host;
- remove a cookie on `Max-Age=0`, a negative `Max-Age`, an empty value, or an
  epoch `Expires` (three spellings Amazon has used);
- fall back to a `.amazon.com` entry if one exists.

The limitations are listed in §19. They are deliberate for the current
minimum fix, not an oversight.

---

## 5. What "signed in" means

The check lives in `CookieStore.hasSession()` and is the same one the desktop
Chrome probes used:

```kotlin
val kdp = headerFor("kdpreports.amazon.com") ?: return false
val authenticated = kdp.contains("at-main=") || kdp.contains("sess-at-main=")
return authenticated && kdp.contains("session-id=")
```

In words:

1. There is a stored header for `kdpreports.amazon.com`.
2. It contains `at-main=` or `sess-at-main=`.
3. It contains `session-id=`.

The `WebView` capture uses the same test before returning a result. The manual
tick shows a short hint if the test fails.

This is a **local** test. It proves the app has a plausible session, not that
Amazon still accepts it. Only a real request can prove that. That is why the app
does not clear the credential when a request fails: a local cookie can be valid
even when one endpoint is temporarily unhappy.

`CookieStore.connected` is a `StateFlow` derived from this check. The UI shows
**Connected** when it is true and **Not connected** when it is false. A separate
persisted `needsReconnect` flag (§10) overrides the display after a real expiry,
so a process restart does not briefly show a false **Connected**.

---

## 6. The login cycle, step by step

### 6.1 First run

1. The user opens **Sync** and taps **Connect KDP** (or the equivalent action on
   the empty Log screen).
2. `EmbersApp` shows `LoginScreen`, which creates a `WebView` and loads
   `https://kdpreports.amazon.com/reports/orders`.
3. Amazon redirects to `www.amazon.com/ap/signin`.
4. The user signs in on Amazon's page. Amazon may ask for a password, an OTP, a
   captcha, or nothing if the device is already trusted.
5. Amazon redirects back to `kdpreports.amazon.com/reports/orders`.
6. `onPageFinished` sees the reports URL and calls `cookieHeaders()`.
7. `cookieHeaders()` reads `CookieManager.getCookie("https://<host>/")` for:
   - `kdpreports.amazon.com`
   - `author.amazon.com`
   - `www.amazon.com`
   - `kdp.amazon.com`
8. It requires an authenticated KDP header (§5). If present, it calls
   `CookieManager.flush()` and passes a `Map<String, String>` of host → header
   to `LoginScreen`'s validation step.
9. `saveSession` stores the headers and immediately makes one authenticated GET
   to the royalties page, outside the sync cooldown (§6.3). The login screen
   stays open while this runs.
10. If Amazon accepts the session, the login screen closes without starting a
    sync. The user starts a run with **Sync now**; a later foreground resume can
    start one automatically only when the opt-in **Sync on app start** setting is
    enabled. If Amazon shows a sign-in/challenge page, the screen stays open with
    a hint so the user can finish signing in and tap the tick again. A transient
    page does not discard the capture.

The capture also happens automatically; the top-bar tick is only a manual
fallback for a page that finished before the user was ready.

The screen's copy is deliberately narrow:

> **Connect KDP**
> Sign in on Amazon. Logophilia Embers never sees your password and keeps only
> the session cookie.

The tick's description is "I've signed in". Tapping it before the reports page
has a usable cookie shows: "Not signed in yet — finish Amazon's sign-in, then
tap the tick." There is no app-side email, password or OTP field. In this
document's terms, "never sees" means the app does not read, store or transmit
the field values; the `WebView` simply renders Amazon's page.

### 6.2 `WebView` configuration

`LoginScreen` sets:

```kotlin
settings.javaScriptEnabled = true          // Amazon's page needs it
settings.domStorageEnabled = true          // Amazon's page needs it
settings.allowFileAccess = false
settings.allowContentAccess = false
settings.mixedContentMode = MIXED_CONTENT_NEVER_ALLOW
settings.setSupportMultipleWindows(false)  // no popups
CookieManager.getInstance().setAcceptCookie(true)
CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
```

Notes:

- **Third-party cookies are enabled** because Amazon's SSO chain hops between
  its own hosts; blocking them can stall the redirect.
- **No `addJavascriptInterface`.** Amazon's page cannot call into app code.
- **No form autofill by the app.** The app never reads or writes a field.
  Android's system autofill may operate at the platform level, outside the
  app's data.
- **No `shouldOverrideUrlLoading`.** Amazon's redirects stay inside the
  `WebView`.
- **The `WebView` is destroyed** when the screen leaves composition, but the
  `CookieManager` jar is process-wide and persistent. `flush()` is called
  before capture so the jar survives a process death.

### 6.3 Capture and validation

`saveLogin` stores every non-empty header, lower-casing host names, and logs
only cookie **names** in debug builds. It persists with `commit()` (synchronous),
not `apply()`.

There is no separate "paste cookies" screen. A bearer session in the clipboard
would add a leak path for no benefit; the `WebView` already has the jar.

The capture is **validated before the login screen closes**. `saveSession`:

1. calls `CookieStore.saveLogin(headers)`, which also clears the previous
   reconnect flag;
2. calls `SyncEngine.validateSession()`, which takes the same mutex as a sync
   and calls `KdpClient.probeSession()`;
3. `probeSession` makes one `GET` to `https://kdpreports.amazon.com/royalties`
   with the stored KDP header and the normal browser-like headers. The response
   is fed through `executeAmazon`, so any rotated `Set-Cookie` is persisted;
4. the result is mapped to a small UI result:

| Result | Meaning | Login screen |
|---|---|---|
| `null` | Amazon served the reports shell | close; no sync starts automatically |
| `SessionExpired` / `NotConnected` | Amazon showed sign-in or refused the session | keep the screen open; ask the user to finish signing in and tap again |
| `NotAuthorized` | signed in, but KDP Reports refused this account | keep the screen open; ask for the publishing account |
| `NotUnmetered` | the check could not run on this link | keep the screen open; the session is saved and will be checked on the next unmetered sync |
| `UnexpectedPage` / `Http` | a transient page or network problem | keep the screen open; the session is saved |

The check is independent of the sync cooldown. A fresh capture is therefore
tested even when a full sync would return `TooSoon`; the cooldown only controls
the expensive report download.

If the user closes the login screen while the check is running, the coroutine is
cancelled. The headers are already stored, so the next launch or sync will test
them. Nothing is cleared.

The probe is deliberately one request. It proves the reports shell is reachable
with the captured cookie; it does not exercise the report POST, the estimates
endpoints or Author Central. Those are covered by the first real sync.

### 6.4 Later launches

On process start:

1. `CookieStore` loads and decrypts the stored headers.
2. `connected` is set from `hasSession()`.
3. Nothing starts automatically unless the opt-in **Sync on app start** setting
   is enabled, in which case a foreground start/resume may start a run when
   connected, unmetered and outside the cooldown. Otherwise a sync begins only
   when the user presses Sync now on the Sync page; the top-bar control only
   opens that page.
4. The requested run proceeds if the cooldown has elapsed. In production the
   cooldown is 10 minutes; active development uses 1 minute (§17 and AGENTS.md).
5. If the request succeeds, the session is still good and `needsReconnect` is
   cleared.
6. If Amazon returns a real sign-in/challenge page, the run fails with
   `SessionExpired`, `needsReconnect` becomes true (and is persisted), and the
   cookies stay.
7. If Amazon returns some other HTML page, the run fails with
   `UnexpectedPage`, and the cookies also stay.

### 6.5 Reconnect

When `needsReconnect` is true, the Sync screen shows:

> **Sign in again**
> Amazon ended the session. Your saved data is safe.
> **Reconnect** · **Disconnect**

**Reconnect** opens the same `LoginScreen` **without clearing anything**. The
`WebView` jar still contains Amazon's device and SSO cookies, so Amazon may:

- prefill the email;
- skip the OTP;
- ask only for the password;
- or, if the device is still fully trusted, land on the reports page with no
  prompt at all.

That is Amazon's decision, not the app's. The app simply does not destroy the
evidence Amazon uses to trust the device.

`needsReconnect` is persisted in the same private preferences as the encrypted
headers. If the process dies, the next launch shows the reconnect card
immediately instead of a false **Connected**; the next sync still tries the
stored session, and a success clears the flag. If the link is metered, the card
remains until the next check. Nothing is lost either way.

### 6.6 Disconnect

**Disconnect** is the only destructive action:

1. Cancel any running sync.
2. `CookieStore.clear()`: remove the encrypted blob and set `connected = false`.
3. `CookieManager.removeAllCookies { CookieManager.flush() }`: clear the
   `WebView` jar **after** the asynchronous removal completes.
4. Reset `needsReconnect`, the message, `syncing` and `failed`.
5. Keep all local sales data.

After a Disconnect, the next sign-in is a full new-device login: email,
password, and whatever OTP/challenge Amazon requires. That is intentional; it is
the "forget this device" action.

### 6.7 State machine

```
                 Connect / Reconnect
No session ──────────────────────────────► WebView sign-in
     ▲                                          │
     │                                          │ reports page + valid cookie
     │                                          ▼
     │                                  Validate (one GET)
     │                                    │             │
     │                              accepted       sign-in / refused
     │                                    │             │
     │                                    ▼             ▼
     │                              Stored session   Login screen stays open
     │                                    │         (cookies retained)
     │                                    │ sync request
     │                                    ▼
     │                        ┌─────── success ───────┐
     │                        │                       │
     │                        ▼                       ▼
     │                  Stored session        sign-in page / 401 / 403
     │                                                │
     │                                                ▼
     │                                      Reconnect needed
     │                                      (cookies retained)
     │                                                │
     │                                                │ Reconnect
     │                                                └──► WebView sign-in
     │
     └──────────────────── Disconnect (explicit only)
```

---

## 7. Storage at rest

### 7.1 What is stored

- A JSON object mapping lower-case host → `Cookie` header, e.g.
  `{"kdpreports.amazon.com":"at-main=…; session-id=…", …}`.
- Encrypted with AES-GCM.
- Stored in the app's private `SharedPreferences` file `embers_session`, key
  `cookie_header`. The preferences key is unchanged from the flat-header era; the
  value format is detected by whether it parses as JSON.
- `android:allowBackup="false"`, so the blob is not in Android backup or
  device-transfer data.

No password, email, username, OTP or form field is written to app storage by the
app. The `WebView` may maintain its own form/autofill data under Android's
control; the app never reads it.

### 7.2 Encryption

`CookieCrypto` uses:

- `AES/GCM/NoPadding`;
- a 128-bit authentication tag;
- a random IV per encryption, stored as `base64(iv):base64(ciphertext)`;
- a key in the Android Keystore, alias `embers.session.v1`;
- no user-authentication requirement, so a sync can run while the screen is off
  and the device is locked.

The key is device-bound: it cannot be exported, and the ciphertext is useless on
another device. Whether the key is hardware-backed depends on the device's
Keystore implementation; the app does not require a TEE or StrongBox.

`decrypt()` returns `null` on any failure. That is deliberate for robustness, but
it means a Keystore or preferences failure looks exactly like "logged out". See
§19.

### 7.3 Legacy migration

0.0.1 and 0.0.2 stored one flat header string. On first load after the upgrade:

1. Decrypt the stored string.
2. Try to parse it as the new JSON object.
3. If it is not JSON, treat it as the legacy flat header and apply it to both
   `kdpreports.amazon.com` and `author.amazon.com`.
4. The next save rewrites it as JSON.

This preserves an existing session across the upgrade without a new login.

### 7.4 What is never stored

- Amazon password.
- Email address or username.
- OTP codes.
- Form fields written by the app (the `WebView`'s platform-managed form/autofill
  store is outside app code and is never read).
- Browser history.
- A copy of the HTML pages.
- The CSRF token (it is read per run from the royalties page and kept in memory
  only).
- S3 URLs (they embed temporary credentials; used in memory, never logged or
  stored).

---

## 8. Using the session after login

### 8.1 Per-host header

Both API clients ask the store for the header of the host they are calling:

```kotlin
val host = url.toHttpUrl().host
.header("Cookie", cookieStore.headerFor(host) ?: throw …NotConnected)
```

There is no shared OkHttp cookie jar. A request to `author.amazon.com` cannot
see `kdpreports.amazon.com`'s host-specific cookies, and vice versa.

There is a network interceptor, `AmazonCookieInterceptor`, but it enforces the
same rule rather than sharing a jar. It runs on every network request,
including each redirect hop, and:

- sends the target host's own header when the target is
  `kdpreports.amazon.com` or `author.amazon.com`;
- removes the `Cookie` header entirely for every other host, including
  `www.amazon.com`, `kdp.amazon.com`, `*.s3.amazonaws.com` and any third party.

The explicit header in `amazonRequest` is still useful for a custom
`OkHttpClient` in tests, but the interceptor is the authority in production.

### 8.2 KDP Reports requests

Base: `https://kdpreports.amazon.com`.

| Request | Method | Headers beyond `Cookie` |
|---|---|---|
| `/royalties` (page shell) | GET | `Accept: text/html,…`, `Accept-Language: en-US`, desktop Chrome UA |
| `/download/report/orders/en_US/ordersReport.xslx` | POST | `Content-Type: application/json`, `X-Requested-With: XMLHttpRequest`, `Referer: /royalties`, `Origin: https://kdpreports.amazon.com`, `Accept`, `Accept-Language`, UA |
| `/reports/royalties/table/titles` | POST | as above |
| `/reports/royalties/marketplaceOverviewV2` | POST | as above |
| `/api/v2/reports/customerPreferences` | GET | `X-Csrf-Token`, `X-Requested-With`, `Content-Type: application/json`, `Referer`, `Origin`, `Accept`, `Accept-Language`, UA |
| `/metadata/customer/accountInfo` | GET | as preferences |

The browser-like headers matter. Without `X-Requested-With`, `Referer` and
`Origin`, Amazon's royalties JSON endpoints answered `400` with an empty body.
That was a real, diagnosed failure; the headers are not decorative.

The CSRF token is not a cookie. It is read from the royalties page's
`<script id="__data__">` bootstrap and sent as `X-Csrf-Token` on the JSON calls.

### 8.3 Author Central requests

Base: `https://author.amazon.com`.

| Request | Method | Headers beyond `Cookie` |
|---|---|---|
| `/marketingAndReports/salesRank` | GET | `Accept: text/html,…`, `Accept-Language: en-US`, `Referer`, desktop Chrome UA |
| `/api/v3/salesRank` | GET | `Accept: application/json, text/plain, */*`, `X-Requested-With: XMLHttpRequest`, `Origin: https://author.amazon.com`, `Referer`, `Accept-Language`, UA |

Author Central uses the same Amazon session. The KDP header works there because
the `.amazon.com` cookies are shared; visiting Author Central adds host-specific
bookkeeping cookies, which stay on that host.

A missing or expired Author Central session is not reliably signalled by status:
Amazon redirects to `www.amazon.com/ap/signin` and returns **HTML with HTTP
200**. The client treats a body starting with `<`, or a `401`/`403`, as expired.

### 8.4 The S3 download

The report POST eventually returns a presigned S3 URL. That request is built
fresh:

```kotlin
Request.Builder().url(url).get().build()
```

No `Cookie`, no `Authorization`, no Amazon headers. The URL is signed for S3
alone. Sending the Amazon session there would leak it to a third party. The
downloaded bytes are checked for the `PK` ZIP signature before being treated as
a workbook.

### 8.5 Redirects

OkHttp follows redirects by default. The final response URL is checked in some
paths (for example, the royalties page must end on `kdpreports.amazon.com`), and
`AmazonCookieInterceptor` re-evaluates the `Cookie` header on every hop:

- a redirect to `author.amazon.com` gets the Author Central header, not the KDP
  header that was on the original request;
- a redirect to `www.amazon.com/ap/signin`, `kdp.amazon.com`, S3 or any other
  host gets **no** `Cookie` header at all.

That is what makes the redirect chain safe without disabling OkHttp's automatic
follows. The only remaining assumption is that the two API host names in
`isApiHost` stay correct; a future Amazon host would need to be added there
deliberately.

If a report POST redirect chain passes through `/ax/claim`, OkHttp has already
turned the original POST into a GET on the claim hop, and the HTML claim page
cannot be completed by the HTTP client (even with `www.amazon.com` cookies).
`KdpClient` closes that response and retries the original report POST once; if
the second attempt still ends in the claim challenge, it throws
`KdpException.ClaimRequired`. `SyncViewModel` then runs one hidden 1 dp WebView
(`LoginScreen(hidden = true)`) loading `/reports/orders` with the persistent
cookie jar while the normal Sync screen stays visible. When the reports page
loads, the session is captured, validated and the original manual sync resumes.
If the WebView lands on a real sign-in page, times out, or validation fails, the
normal login UI is shown for user input; if the claim survives the refresh or
the user cancels, the session falls back to **Reconnect**. The POST retry remains
bounded to one per report download.

---

## 9. Session refresh and cookie rotation

Amazon does not issue a session once and leave it alone. It rotates
`session-token` and may refresh other cookies in `Set-Cookie` during a run. A
client that ignores those responses can invalidate its own session, especially
during a long backfill.

The app therefore feeds every authenticated Amazon response back into the store:

```kotlin
private fun rememberCookies(response: Response) {
    val setCookies = response.headers("Set-Cookie")
    if (setCookies.isEmpty()) return

    val url = response.request.url
    if (!isAmazonHost(url.host)) return
    if (isSignInOrChallenge(url)) return
    cookieStore.saveFromResponse(url, setCookies)
}
```

Rules:

1. **Amazon hosts only.** A `Set-Cookie` from any other host is ignored. This
   prevents a redirect target from writing into the session.
2. **Authenticated responses only.** A sign-in, captcha, MFA or challenge page
   is skipped. Those pages can expire `at-main` or reset `session-id`; merging
   them would corrupt a session that is merely being challenged.
3. **Same host only.** The merge updates the responding host's header, falling
   back to `.amazon.com` if one is stored. It never creates a new host entry.
4. **Replace, don't append.** If the same cookie name appears again, the new
   value replaces the old one.
5. **Deletions are honoured.** `Max-Age=0`, a negative `Max-Age`, an empty value,
   or an epoch `Expires` removes the cookie.

The KDP client rebuilds the report request on every poll for the same reason: a
`session-token` rotated by a `202` must be the one sent on the next poll, not the
one captured before the first request.

### 9.1 What counts as a sign-in or challenge page

`AmazonSession.kt` checks the final URL for:

- `/ap/signin`
- `/signin`
- `/ax/claim`
- `/errors/`
- `validatecaptcha`
- `/ap/cvf`
- `/ap/mfa`
- `/ap/challenge`

If the URL does not look like one of those, the body is checked as a fallback
for `Amazon Sign-In`, `ap_signin` or `auth-workflow` in the first 4,000
characters.

Only an Amazon host can match. A non-Amazon page with `/ap/signin` in its path
is not treated as an Amazon sign-in.

### 9.2 Why merge only after authentication

The old code merged every `Set-Cookie` before checking whether the response was
authenticated. A redirect to sign-in could therefore write sign-in-page cookies
into the stored header, including expiring the session values. The current order
is deliberate:

```
send request → receive response → classify → merge only if authenticated
```

The classification is based on the final URL and, for HTML, the body. A `200`
HTML page is not automatically an expiry; it must look like a sign-in/challenge
page.

---

## 10. Expiry, failure taxonomy and UI behaviour

### 10.1 The rules

| Condition | Exception | Credential | UI |
|---|---|---|---|
| No stored authenticated KDP header | `NotConnected` | unchanged | Connect |
| Real Amazon sign-in/challenge page | `SessionExpired` | **kept** | Sign in again / Reconnect |
| `401`/`403` from the report POST | `NotAuthorized` | kept | "KDP Reports refused this account" |
| `401`/`403` from the royalties page shell | `NotAuthorized` | kept | "KDP Reports refused this account" |
| `401`/`403` from a JSON GET | `SessionExpired` | **kept** | Sign in again / Reconnect |
| Other HTML page, not a sign-in page | `UnexpectedPage` | **kept** | "Amazon returned a page… try again" |
| Other non-2xx | `Http(code)` | kept | HTTP code |
| Network failure | `Http(0)` | kept | generic |
| Report build says `ERROR` | `ReportFailed` | kept | try later |
| Polling exceeds the limit | `Timeout` | kept | try later |
| Downloaded file is not a workbook | `NotAWorkbook` | kept | unreadable file |
| Link turns metered mid-run | `NotUnmetered` | kept | unmetered-only note |

The important column is **Credential**. Only **Disconnect** clears it; login and
cookie rotation update it. A failed request never clears the stored cookie or the
`WebView` jar.

### 10.2 `SessionExpired` vs `UnexpectedPage`

This distinction is the core of the minimum fix.

- **`SessionExpired`** means Amazon showed its sign-in or challenge page, or
  refused the session on a JSON call. That is real evidence the session is gone.
  The app asks the user to reconnect but keeps everything.
- **`UnexpectedPage`** means Amazon returned HTML that is not a sign-in page: a
  maintenance page, an error page, a bot check, a changed endpoint, a proxy
  page. That is **not** proof the session is gone. Treating it as expiry is what
  caused unnecessary logins.

The report POST ends on `www.amazon.com/ax/claim` when the stored session cannot
be claimed. The HTTP client retries the report POST once, then raises
`ClaimRequired` rather than `SessionExpired`; the UI runs a hidden 1 dp WebView
with the existing jar to refresh the session automatically and resumes the
sync. Only if that WebView lands on a real sign-in page, times out, fails to
validate, or the claim survives does the normal Login/Reconnect UI appear. Any
other HTML page remains `UnexpectedPage`.

`UnexpectedPage` is a new exception in 0.0.3. It maps to:

> Amazon returned a page instead of the report. Try again later.

### 10.3 How the UI reacts

`SyncViewModel.sync()` catches `KdpException`. A `ClaimRequired` error first
requests one hidden automatic WebView refresh (`autoRefreshRequested`) and
resumes the sync after the capture validates; a second claim bounce or a real
`SessionExpired` sets `needsReconnect`:

```kotlin
if (error is KdpException.ClaimRequired && !claimRefreshAttempted) {
    claimRefreshAttempted = true
    _autoRefreshRequested.value = true
} else {
    if (error is KdpException.ClaimRequired || error is KdpException.SessionExpired) {
        SessionTrace.log("session expired: keeping cookies, asking to reconnect")
        cookieStore.markReconnectNeeded()
    }
    _message.value = SyncMessage.Failed(error)
}
```

`SyncScreen` computes:

```kotlin
val connected = state.connected && !sessionExpired
```

So an expired-but-stored session shows the reconnect card, not a false
"Connected". The card offers **Reconnect** and **Disconnect**. The failed-sync
message is also shown.

`needsReconnect` lives in `CookieStore`, so it survives process death. A
successful validation or sync calls `markValidated()`; a capture calls
`saveLogin()`, which clears the old flag; `signOut()` calls `clear()`, which
also clears it. A `NotAuthorized` response is not an expiry and does not set the
flag; the Sync screen shows the "sign in with the publishing account" message
instead.

### 10.4 Auxiliary phases and expiry

The order-report path is the only phase that currently escalates
`SessionExpired` to the UI:

- `walkDays` / `seedMonthly` → `downloadDay` / `downloadMonth` → propagates.
- `syncEstimates` catches `SessionExpired` per month and stops that month; it
  does **not** fail the run.
- `syncSalesRanks` is wrapped in a catch-all and never fails the KDP sync.
- Covers are best-effort.

This is intentional: an auxiliary endpoint must not turn a successful report
sync into a reported failure. The consequence is that an expiry first seen in
the estimates or ranks phase is retried on the next sync rather than prompting
immediately. See §19.

The post-capture probe is the exception: it runs before the first full sync and
escalates a real sign-in page immediately, while the `WebView` is still open.

### 10.5 Cooldown and failure

`lastSyncAt` is saved only after the report phase succeeds. A failure leaves it
untouched, so the next attempt is allowed immediately. A successful run arms the
cooldown:

- production: 10 minutes;
- active development: 1 minute (see `AGENTS.md`).

`TooSoon` is not an error. The Sync screen already shows the countdown.

---

## 11. WebView and OkHttp: one session, two clients

### 11.1 The situation

The `WebView` and OkHttp share one captured session. That is unavoidable if the
app is to avoid a browser at runtime, but it has consequences:

- Both present the same `session-id` and auth token to Amazon.
- Amazon may rotate `session-token` in response to either client.
- The other client can still be holding the previous value.

This is the "two clients, one session" problem. It is not the same as logging in
on two phones: two separate logins create two different `session-id`s and two
independent sessions. Here there is one session presented by two code paths.

The app mitigates it by:

- treating the `WebView` as a **login-only** client: it is destroyed after
  capture and makes no API calls afterwards;
- keeping the stored header current from every authenticated response;
- rebuilding the report request each poll;
- not clearing the `WebView` jar on expiry;
- scoping the cookie on every redirect hop, so a redirect cannot carry the KDP
  header to another host;
- using browser-like headers so the API client looks less like a separate
  automation client.

It cannot eliminate it entirely. A `WebView` page load and an API call can still
race, and Amazon can invalidate a token for its own reasons.

**Why the WebView is not cleared after capture.** Publisher Champ's browser
setup logs the browser out after submitting cookies, to make the app the only
client. That is the right trade-off for a desktop extension, but the wrong one
here: the `WebView` jar is also the store of Amazon's device-trust cookies, and
clearing it would bring back the password + OTP login that the non-destructive
expiry work removed. The `WebView` is not an active second client after capture;
it is only reopened for an explicit reconnect, where Amazon's own page decides
what to ask for. This is a deliberate rejection, not an oversight.

### 11.2 Why the WebView jar must survive expiry

The old `clearSession()` called `CookieManager.removeAllCookies()` whenever the
API session expired. That wiped Amazon's device-trust cookies along with the
session:

- `ubid-main`
- `sst-main`
- `sso-state-main`
- `at-main`
- `session-id`

Amazon then saw a brand-new device and demanded email + password + OTP. The
session had expired, but the app also destroyed the evidence that would have
made the next login easy.

The current design keeps the jar on expiry and clears it only on explicit
Disconnect. That is why a reconnect can be password-only.

### 11.3 `removeAllCookies` ordering

`CookieManager.removeAllCookies(callback)` is asynchronous. Calling `flush()`
immediately afterwards can run before the removal has completed, leaving
cookies on disk. The current code waits for the callback:

```kotlin
CookieManager.getInstance().removeAllCookies {
    CookieManager.getInstance().flush()
}
```

This matters only for Disconnect, but it is the difference between "signed out"
and "looks signed out until the next launch".

### 11.4 User-agent mismatch

The `WebView` sends Android's `WebView` user agent. OkHttp sends a desktop Chrome
user agent:

```
Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36
(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36
```

Amazon has not been observed to reject this, and the desktop probes worked with
a plain HTTP client. The live capture on 15 December 2026 also survived a
process restart with the mismatch in place.

Aligning them is still a candidate improvement, but it is **not** part of the
current change. It is a visible behaviour change at the login page (a desktop
user agent in a mobile `WebView` may change the layout Amazon serves) and it
needs its own live login test. §19.3 records the experiment and the rollback
rule.

---

## 12. Security and privacy analysis

### 12.1 What the credential is

The stored cookie header is a **bearer credential**. Anyone who obtains it can
act as the signed-in user for the life of the session, without knowing the
password or OTP. It is therefore treated as sensitive:

- encrypted at rest;
- excluded from backup;
- never logged;
- never sent to a non-API host: `AmazonCookieInterceptor` scopes every redirect
  hop (§8.5);
- never sent on the S3 download;
- cleared on explicit Disconnect.

### 12.2 Threat model

| Threat | Mitigation | Residual |
|---|---|---|
| Another app reads the credential | Private prefs + Keystore-encrypted blob; Android sandbox | Root/compromised device can act as the app |
| Credential in a backup | `allowBackup="false"` | None known |
| Credential in logs | No value logging; debug trace logs names only; release has no trace | Debug builds can show cookie names |
| Credential sent to S3/third party | S3 request built with no cookies; redirect interceptor drops `Cookie` for every non-API host | The API-host allow-list is a fixed two names (§19.4) |
| Credential overwritten by another host | Host-keyed headers | Same-host `Set-Cookie` is trusted by design |
| Credential wiped by an error | Only Disconnect clears | A Keystore failure looks like logout |
| Password captured by the app | No password field, no JS bridge, no field reads | System autofill is outside app control |
| Session stolen in transit | HTTPS; OkHttp default certificate validation | No certificate pinning (deliberate) |
| Cross-site request forgery on Amazon | Amazon's own CSRF token; app reads it, does not bypass it | None specific to the app |

### 12.3 No certificate pinning

The app does not pin Amazon certificates. Pinning Amazon's CDN and API
certificates would break on rotation and is brittle for a sideloaded app. The
app relies on the platform trust store and HTTPS. This is a deliberate trade-off,
not an oversight.

### 12.4 Debug logging

`SessionTrace` is compiled into the app but guarded by `BuildConfig.DEBUG`:

```kotlin
fun log(message: String) {
    if (BuildConfig.DEBUG) Log.i(TAG, message)
}
```

It logs:

- `WebView` host and path;
- captured host names and cookie **names**;
- per-host cookie-name changes;
- the royalties page host/path/status;
- the final URL, status, content type and first 120 characters of an unexpected
  HTML response;
- whether cookies were skipped as a challenge.

It does **not** log cookie values, passwords, emails, OTPs or the CSRF token.
The first 120 characters of an HTML page could theoretically contain a token; in
practice the pages observed begin with ordinary markup, and this is debug-only.
Release builds do not execute the call.

The `ARCHITECTURE.md` security checklist historically said "no `Log.*` calls". That is
now "no logging in release; debug-only session tracing logs names and hosts,
never values."

### 12.5 Data minimisation

- Only the four Amazon hosts in the sign-in chain are captured.
- Only the API hosts actually used are read back.
- Covers go to `m.media-amazon.com` with no cookies.
- No account profile, email or customer id is stored.
- Author Central's author id is parsed per run and not persisted as a credential.

### 12.6 Local data

The session is separate from sales data. Disconnect clears the session but keeps
the local database and archived source files. There is no "clear local data"
action; wiping sales data is not part of disconnect.

---

## 13. Evidence: the 15 December 2026 capture

This is the live login and persistence check on the emulator, debug build,
`EmbersSession` trace enabled. Cookie values are omitted; only names are shown.

### 13.1 The login

```
12-15 19:27:13.356  webview start host=www.amazon.com path=/ap/signin
12-15 19:27:13.694  webview done  host=www.amazon.com path=/ap/signin
12-15 19:28:27.901  webview start host=kdpreports.amazon.com path=/reports/orders
12-15 19:28:28.191  webview done  host=kdpreports.amazon.com path=/reports/orders
12-15 19:28:28.199  capture hosts=[author.amazon.com, kdp.amazon.com,
                                   kdpreports.amazon.com, www.amazon.com]
                    kdp=at-main,csm-hit,i18n-prefs,lc-main,sess-at-main,
                        session-id,session-id-time,session-token,sid,sp-cdn,
                        sso-state-main,sst-main,ubid-main,x-main
12-15 19:28:28.199  login host=kdpreports.amazon.com names=<same as above>
12-15 19:28:28.200  login host=author.amazon.com names=<same, no csm-hit>
12-15 19:28:28.200  login host=www.amazon.com names=<same + id_pk,id_pkel,rxc>
12-15 19:28:28.200  login host=kdp.amazon.com names=<same, no csm-hit>
```

Interpretation:

- The user spent about 74 seconds on the sign-in page (19:27:13 → 19:28:27).
  That is consistent with typing a password and completing whatever Amazon
  asked for.
- The final page was `kdpreports.amazon.com/reports/orders`, not a sign-in page.
- All four hosts yielded headers. The KDP header passed the authentication
  check.
- `www.amazon.com` carried extra identity cookies (`id_pk`, `id_pkel`, `rxc`).
- The capture is host-aware: four separate headers, not one merged string.

This trace predates the post-capture probe. A current login adds a
`probe host=kdpreports.amazon.com path=/royalties code=200` line immediately
after the `login host=…` lines, before the login screen closes.

### 13.2 The first sync

With the current build, the login's `probe` line would appear before this
`royalties page` line; both use the same endpoint, but the probe is the
post-capture check and the later line is the estimates phase.

```
12-15 19:28:36.237  royalties page host=kdpreports.amazon.com path=/royalties code=200
12-15 19:28:48.484  cookies host=author.amazon.com
                    names=ac-aa,ac-aid,at-main,i18n-prefs,lc-main,sess-at-main,
                          session-id,session-id-time,session-token,sid,sp-cdn,
                          sso-state-main,sst-main,ubid-main,x-main
```

Interpretation:

- The royalties page returned `200` on the correct host. The stored KDP session
  worked immediately.
- Author Central's response added `ac-aa` and `ac-aid` **only to the
  `author.amazon.com` header**. The KDP header was unchanged. Under the old flat
  merge, those names would have been mixed into the KDP header.
- The first sync completed and imported 1 window.

### 13.3 The persistence test

The app was force-stopped and relaunched:

```
12-15 19:29:43.515  royalties page host=kdpreports.amazon.com path=/royalties code=200
```

No `webview start`, no sign-in page, no `SessionExpired`. The stored session
survived a process restart and was accepted by Amazon on the next sync.

This is the test that matters: not "did the capture work once", but "does a cold
launch still work without the `WebView`".

### 13.4 What the capture does not prove

- It does not prove the session will last days or weeks. That is Amazon's call.
- It does not prove the `WebView` and OkHttp will never race. They can.
- It does not prove every reconnect will be password-only. Amazon's risk engine
  decides.
- It is one account on one emulator on one day.

It does prove that the app no longer destroys a working session on a transient
HTML page, and that host-aware storage prevents cross-host cookie damage.

---

## 14. Why the reconnect needed only a password

Observed on 2026-12-15: after the old session expired, tapping **Reconnect**
showed Amazon's sign-in page with the email already filled in, and no OTP was
requested.

No app code was added for this. The explanation is the change in what the app
**kept**:

- The old expiry path cleared the encrypted cookie **and** all `WebView`
  cookies. That removed `ubid-main`, `sst-main`, `sso-state-main`, `at-main` and
  `session-id` from the browser jar.
- Amazon likely saw a device with no trust history and asked for email +
  password + OTP.
- The new expiry path keeps both. The `WebView` still presents the device and
  SSO cookies, so Amazon prefilled the email and skipped the OTP.

Caveats:

- This is Amazon's risk engine, not a documented API. It can change.
- It depends on the `WebView` jar surviving. A Disconnect, an app data wipe, a
  new device, or Android clearing WebView storage will bring back the full
  login.
- A password-only reconnect is a **convenience**, not a guarantee. The app must
  still handle a full login gracefully.

The security trade-off is deliberate: keeping device-trust cookies means the
next login is easier, but it also means the device remains recognisable to
Amazon. That is the same trade-off a browser makes when it stays signed in. The
user can always choose Disconnect to forget the device.

---

## 15. How long a session lasts

Amazon does not publish a lifetime for KDP report sessions. What is known:

- The app's own live checks show a session can survive a cold app start and
  repeated syncs on the same day.
- Third-party KDP tools report normal cookie life in the **7–14 day** range.
  Publisher Champ's public guidance puts it at roughly **7 days**, with users
  seeing up to about two weeks.
- Publisher Champ's browser setup is reported to log out of the browser after
  capturing cookies, specifically to avoid two clients using one session. That
  is the same conflict described in §11.
- Amazon made KDP changes in November 2026 that users report as causing more
  frequent disconnections across third-party tools.

The app cannot extend Amazon's server-side lifetime. It can only avoid
self-inflicted loss:

- do not clear cookies on a transient page;
- keep rotated cookies current;
- keep host-specific cookies separate;
- keep the `WebView` device-trust jar;
- use browser-like request headers.

A reasonable expectation is that the session will still expire every week or
two, and that a reconnect will usually be password-only. If Amazon changes its
policy, the app will need to change with it.

### 15.1 Operational guidance for a long test

- Leave the app installed and signed in.
- Use it normally; a sync on open is enough.
- Do not tap Disconnect unless you want a full new-device login.
- If it asks to reconnect, note whether the email was prefilled and whether an
  OTP was requested. That tells you whether the device-trust jar survived.
- Capture `adb logcat -s EmbersSession:I` around the failure if you want the
  exact host/path that triggered it.

---

## 16. Troubleshooting a login or a reconnect

### 16.1 Enable the trace

Use a debug build, then:

```sh
adb logcat -c
adb logcat -v time -s EmbersSession:I AndroidRuntime:E
```

Release builds do not log.

### 16.2 Read the sequence

A healthy first login looks like:

```
webview start host=www.amazon.com path=/ap/signin
webview done  host=www.amazon.com path=/ap/signin
webview start host=kdpreports.amazon.com path=/reports/orders
webview done  host=kdpreports.amazon.com path=/reports/orders
capture hosts=[...] kdp=at-main,...,session-id,...
login host=kdpreports.amazon.com ...
probe host=kdpreports.amazon.com path=/royalties code=200
royalties page host=kdpreports.amazon.com path=/royalties code=200
```

A healthy later launch looks like:

```
royalties page host=kdpreports.amazon.com path=/royalties code=200
```

with no `webview start`.

### 16.3 Symptom table

| Symptom | Likely cause | What to check | Action |
|---|---|---|---|
| Login screen never closes | Page never reached `/reports`; capture check failed | Last `webview done` host/path; `capture` line absent | Finish Amazon's flow; use the tick; check for a challenge page |
| Tick shows "waiting" hint | `cookieHeaders()` returned null | KDP header missing `at-main`/`sess-at-main` or `session-id` | Ensure the page is the reports page, not a sign-in/challenge |
| Login screen stays open with "Amazon did not accept that session yet" | The post-capture probe ended on a sign-in/challenge page or `401` | `probe host=… path=… code=…` | Finish Amazon's sign-in in the still-open page and tap the tick again; the cookies are kept |
| Login screen says the session was saved but could not be checked | Probe was metered, transient, or returned `UnexpectedPage` | `probe` line or its absence | Close; the next unmetered sync checks it; nothing is cleared |
| Connected, but sync says session expired | Stored cookie no longer accepted | `royalties page` line; final host/path | Reconnect; cookies are kept |
| `UnexpectedPage` | Non-sign-in HTML from Amazon | `download html … signIn=false`; content type; prefix | Retry; cookies are kept |
| `NotAuthorized` | Signed-in Amazon account cannot access KDP Reports | `sync_err_access` copy | Disconnect and sign in with the publishing account |
| `Http(400)` on estimates | Missing browser-like headers | Request headers in code | Fixed in 0.0.2/0.0.3; verify build |
| Reconnect loops | Amazon keeps rejecting the session | `capture` names; `royalties page` host/path | Disconnect, then full login |
| Reconnect asks for email + OTP | `WebView` jar was cleared or device not trusted | Was Disconnect tapped? App data cleared? | Expected after Disconnect; otherwise inspect |
| App looks logged out after a Keystore change | `CookieCrypto.decrypt()` returned null | No distinct error exists | Sign in again; see §19 |
| Sync button disabled | Metered/offline network, cooldown, or sync running | Sync screen copy | Use unmetered Wi-Fi; wait for cooldown |

### 16.4 Useful commands

```sh
# Version actually installed
adb shell dumpsys package eu.logophilia.embers | grep -E 'versionName|versionCode'

# Is a session blob present? (encrypted; this only proves the file has a value)
adb shell run-as eu.logophilia.embers ls shared_prefs

# Capture only the session trace
adb logcat -v time -s EmbersSession:I

# Force a cold start
adb shell am force-stop eu.logophilia.embers
adb shell am start -n eu.logophilia.embers/.MainActivity
```

### 16.5 What *not* to do when debugging

- Do not tap Disconnect to "fix" a transient failure. It destroys the
  device-trust jar and turns a password-only reconnect into a full login.
- Do not clear app data to test persistence; that also deletes the local sales
  database.
- Do not log cookie values. The trace logs names for a reason.

---

## 17. Design history

### 17.1 0.0.1 — first signed release

- Single flat `Cookie` header, captured from `kdpreports.amazon.com` only.
- Sent as a raw header on the report POST.
- Any HTML `200` from the report POST treated as `SessionExpired`.
- `SyncViewModel` cleared the encrypted cookie **and** all `WebView` cookies on
  expiry.
- Result: every real or apparent expiry caused a full email + password + OTP
  login on the next launch.

### 17.2 0.0.2 — royalties and estimates

- Added the royalties page JSON, CSRF token, base currency and per-title
  estimates.
- Added Author Central Sales Rank.
- The auth design was still flat-header and destructive on expiry.
- `mergeCookieHeader` merged every `Set-Cookie` by cookie name, ignoring
  `Domain`, `Path` and expiry, and did so **before** checking whether the
  response was authenticated.
- Result: the same repeated-login problem, plus a new way for Author Central
  responses to corrupt KDP cookies.

### 17.3 0.0.3 — A–F login hardening

**A — non-destructive expiry**

- `SessionExpired` no longer clears the stored cookie or the `WebView` jar.
- Added `needsReconnect` and the **Sign in again → Reconnect** UI.
- Only **Disconnect** clears the credential.
- Added `UnexpectedPage` for non-sign-in HTML, so a transient page is not an
  expiry.
- Fixed `removeAllCookies` to flush after the callback.

**B — host-aware cookies**

- `CookieStore` now stores one header per host, with legacy migration.
- Login captures `kdpreports.amazon.com`, `author.amazon.com`,
  `www.amazon.com` and `kdp.amazon.com`.
- `Set-Cookie` is merged only into the responding Amazon host, and never from a
  sign-in/challenge page.
- `KdpClient` and `AuthorCentralClient` use `cookieStore.headerFor(host)`.
- The report POST now sends `X-Requested-With`, `Referer` and `Origin`; the
  royalties page asks for HTML like a navigation.
- Added `AmazonSession.kt` (host and challenge classification) and
  `SessionTrace.kt` (debug-only names/hosts trace).
- Added unit tests for sign-in detection, Amazon-host matching, and cookie
  deletion.

**C — validate immediately after capture**

- `LoginScreen` now keeps the `WebView` open while `SyncViewModel.saveSession`
  makes one authenticated GET (`KdpClient.probeSession`) to the royalties page.
- The check is independent of the sync cooldown.
- A real sign-in/challenge page or `401` is shown as a hint in the login screen;
  a transient page is `UnexpectedPage` and keeps the capture.
- A signed-in account that KDP refuses is `NotAuthorized`, not an expiry.
- Rotated cookies from the probe are persisted before the screen closes.

**D — single-owner session (partly deliberate)**

- The `WebView` is login-only and is destroyed after capture; it makes no API
  calls.
- The jar is deliberately **not** cleared after capture: it holds the
  device-trust cookies that make a password-only reconnect possible.
- User-agent alignment is **not** part of this change. It is a visible login
  behaviour change and needs a separate live test; see §19.3.

**E — request fidelity and redirect safety**

- Added `AmazonCookieInterceptor` as an OkHttp **network** interceptor. It runs
  on every request and every redirect hop, sends only the target API host's
  header, and removes `Cookie` entirely for `www.amazon.com`, `kdp.amazon.com`,
  S3 and any other host.
- The report POST and estimates calls already had `X-Requested-With`, `Referer`
  and `Origin`; the royalties page and Author Central page GETs now ask for HTML
  explicitly, and the Author Central rank GET sends `X-Requested-With` and
  `Origin`.
- `CookieStore` persists with `commit()`; the old `apply()` race is gone.

**F — make periodic re-auth cheap**

- Local data is never touched by an expiry or a Disconnect.
- The reconnect state is persisted (`CookieStore.needsReconnect`), so a process
  restart does not show a false **Connected**.
- Reconnect is one tap and keeps the cookies; the copy points out that an
  authenticator app is faster than SMS if Amazon asks for a code.
- The product does not promise "never sign in again"; it promises "rarely, and
  without losing data".

### 17.4 0.0.4 — claim hop and release

- `www.amazon.com` gets only its exact stored header on `www.amazon.com` hops,
  and a report POST whose redirect chain passed through `/ax/claim` is retried
  once; a surviving claim bounce remains `SessionExpired`.
- Debug-only hop/claim tracing logs metadata and cookie names, never values.
- For the 0.0.4 release, `SyncEngine.MIN_INTERVAL_MS` is restored to the
  production 10-minute value (`10L * 60L * 1000L`) and `sync_exit_timeout`
  matches it. During active development it is set back to 1 minute
  (`1L * 60L * 1000L`) per `AGENTS.md`.

### 17.5 Post-0.0.4 claim refresh (2026-12-17)

- The 0.0.4 exact-www-cookie attempt failed live: sending the `www.amazon.com`
  header to `/ap/signin` produced a 200 sign-in page instead of the claim
  hand-off, and `/ax/claim` returned 200 HTML with or without that header, so
  the POST retry could not complete it. Reverted the cookie allow-list to the
  two API hosts only.
- `KdpException.ClaimRequired` now distinguishes a report-request claim bounce
  from a real expiry. `SyncViewModel` requests one automatic refresh; the
  WebView runs hidden at 1 dp while the Sync screen stays visible, loads
  `/reports/orders` with the persistent cookie jar, captures and validates the
  session, then resumes the original manual sync. A non-reports page, timeout or
  validation failure reveals the normal login UI; a cancelled refresh or a
  claim that survives falls back to Reconnect.
- Live-verified on the Android 10 emulator at 00:24: real claim hop
  (`/ax/claim`) -> automatic WebView refresh -> capture validation ok ->
  report POST 200 -> sync complete, with no Reconnect. The hidden 1 dp variant
  was verified with a forced claim path at 00:31: UI stayed on the Sync screen
  at 0.6 s and 2.6 s while the WebView captured/validated in the background and
  the sync completed. This work shipped in 0.0.5.

### 17.6 Version naming

`versionCode` and `versionName` change only when a release is cut, on direct
instruction. The 0.0.5 release carries version `0.0.5 (5)` and restores the
production 10-minute sync cooldown after active development.

---

## 18. Deliberately rejected approaches

| Approach | Why rejected |
|---|---|
| Store the Amazon password and log in automatically | Violates the security model and Amazon's terms; creates a far worse credential to protect; breaks MFA. |
| Paste a cookie string from a desktop browser | Adds a clipboard/leak path; the in-app `WebView` already has the jar; no benefit. |
| Read or autofill the login form | The app must never touch the password; Amazon's page owns the fields. |
| Inject JavaScript to scrape the page | Unnecessary for a cookie-based flow; increases attack surface and fragility. |
| Use a global OkHttp `CookieJar` shared with the `WebView` | The `WebView` jar is not directly available to OkHttp; a shared jar would still be two clients and would widen the host scope. |
| Clear the `WebView` on every expiry | Destroys device trust and forces password + OTP; the direct cause of the original problem. |
| Clear the `WebView` after capture to make the app the only client | The `WebView` is already login-only and makes no API calls after capture; clearing its jar destroys the device-trust cookies and brings back the OTP. Publisher Champ's desktop-browser trick is not worth that trade here. |
| Align the `WebView` and OkHttp user agents without a live test | Changes the page Amazon serves at login; the benefit is unproven; it needs its own milestone and a rollback rule. |
| Treat any HTML as expiry | Turns maintenance/error pages into logins; replaced by `UnexpectedPage`. |
| Background keep-alive, polling or periodic sync | Battery is a first-class constraint; background work is explicitly out of scope; it would also look more like automation to Amazon. |
| Certificate pinning | Brittle across Amazon certificate rotation; the platform trust store is sufficient for a sideloaded app. |
| A full browser engine on device | Size, battery and complexity for no protocol benefit; the flow works with a plain HTTP client once cookies are captured. |
| Merge every `Set-Cookie` | Sign-in/challenge pages can corrupt the session; only authenticated Amazon responses are merged now. |
| Treat two phones as "one session" | Separate logins create separate `session-id`s; the real conflict is `WebView` + OkHttp sharing one capture. |

---

## 19. Known limitations and candidate improvements

These are **not implemented**. They are recorded so the next change is informed
and so an Amazon reviewer can see the boundaries.

### 19.1 Not a full RFC 6265 cookie jar

The store is a host-keyed header map. It does not evaluate `Domain`, `Path`,
`Secure`, `SameSite` or per-cookie expiry. Consequences:

- A cookie scoped to a specific path is sent to every path on that host
  (over-broad, low risk on Amazon).
- A cookie's own expiry is not tracked; Amazon's `Set-Cookie` deletions are
  honoured, but a cookie that silently ages out is only noticed when a request
  fails.
- The `.amazon.com` fallback is partial: API responses do not create new
  domain entries.

A future version could persist a real jar (host, name, value, domain, path,
expiry, secure) and serialise it. That is a larger change than the current
minimum.

### 19.2 Post-capture validation is one GET

The probe checks that the royalties shell loads with the captured cookie. It
does not exercise the report POST, the estimates endpoints or Author Central; a
capture can therefore pass the probe and still fail the first full sync. That
failure is now non-destructive and retried, so the cost is one failed run rather
than a lost session. A future version could add a cheap probe per phase, but
that adds requests and Amazon surface for little benefit.

### 19.3 User-agent mismatch (deferred experiment)

The `WebView` sends Android's UA; OkHttp sends desktop Chrome. The live capture
worked with the mismatch, so it is not part of the current change. A separate
milestone could capture the `WebView` UA and use it in OkHttp (or set the
`WebView` to the desktop UA), then run a live login plus a 24-hour persistence
test. Roll back if the login layout, the redirect chain or the session lifetime
regresses.

### 19.4 Redirect scope is host-scoped, with a fixed host list

`AmazonCookieInterceptor` removes `Cookie` for every non-API host, including
`www.amazon.com`, `kdp.amazon.com` and S3. The residual is that `isApiHost`
recognizes exactly two host names; a future Amazon API host would silently lose
its cookie until it is added there. That is deliberate: a new host should be a
reviewed change, not an automatic `*.amazon.com` wildcard.

### 19.5 Decrypt failure is indistinguishable from logout

`CookieCrypto.decrypt()` returns `null` on any failure. A Keystore reset, a
preferences corruption or a device restore looks like "not connected". A future
version could distinguish "no credential" from "credential unreadable" and show
a specific message.

### 19.6 Reconnect flag can be stale

`needsReconnect` is now persisted, so a process death shows the reconnect card
instead of a false **Connected**. It can still be stale if Amazon would accept
the session again; a successful sync clears it. If the link is
metered, the card remains until a check can run. A future version could store a
last-checked timestamp and say "not checked since …" instead of implying the
failure is current.

### 19.7 Auxiliary expiry is silent

`syncEstimates` and `syncSalesRanks` swallow `SessionExpired`. A session that
fails first in an auxiliary phase is retried next run rather than prompting.
This is deliberate for sync robustness, but a future version could surface a
non-fatal "session may need attention" state.

### 19.8 No Amazon blessing

The app uses Amazon's own pages and endpoints as a signed-in user. It is not
affiliated with Amazon and has no formal approval. If Amazon objects to a
specific behaviour, the trace and this document are intended to make the
behaviour easy to review and change.

### 19.9 US KDP site only

The sign-in URL and the report POST are hard-coded to `en_US` and
`kdpreports.amazon.com` (`LoginScreen.REPORTS_URL`, `KdpClient.ENDPOINT`). The
login flow described here works for the US KDP Reports site. Other Amazon
marketplaces would need a discovered locale/host mapping and a fallback to
`en_US`; the app must not guess a locale from the device. Tracked in `TODO.md`.

---

## 20. Notes for an Amazon review

A plain-language description that can be shared:

> Logophilia Embers is a small, sideloaded Android app that lets a publisher read
> their own KDP sales reports. To sign in, the app opens Amazon's own sign-in
> page inside an embedded browser. The publisher types their password and any OTP
> directly into Amazon's page; the app does not read, store or transmit them.
>
> After the publisher signs in, the app copies the session cookies that Amazon's
> page has already set and checks them with one request to the same reports page
> before closing the sign-in view. If Amazon asks for sign-in again, the
> publisher can finish there and retry; the app does not discard the capture.
> The cookies are stored encrypted on the device with a device-bound key and
> used to request the same KDP reports, royalties figures and Author Central
> sales ranks that the publisher can open in the KDP web interface. Cookies are
> sent only to the two Amazon API hosts; a redirect to any other host carries
> none, and the presigned file-download host never receives a cookie. No data is
> sent to any other service.
>
> The app does not automate sign-in, solve captchas, bypass OTP, scrape other
> pages, change account settings, or run in the background. Syncs are manual by
> default (or the opt-in foreground start/resume run), at most once every ten
> minutes in production, and only over Wi-Fi/unmetered connections. There is no
> analytics, telemetry or cloud storage.
> All sales data stays in a local database on the device.
>
> When Amazon ends the session, the app keeps the cookies and asks the publisher
> to reconnect, so Amazon can recognise the device and avoid an unnecessary
> new-device verification. The publisher can clear the session at any time with
> Disconnect.

Specific points a reviewer may want to confirm:

- **Only the publisher's own account.** The app has no server component and no
  multi-user access.
- **No credential automation.** The password is never stored.
- **No extra data collection.** Requests are limited to the reports, royalties,
  sales rank and cover endpoints listed in §8.
- **Rate.** One sync every ten minutes at most, only when the user starts it or
  the opt-in foreground start/resume setting fires; no background.
- **Scope.** The app does not read Amazon Ads, orders, payments or any other
  account area.
- **Removal.** Disconnect clears the session; uninstalling removes the local
  database and files.

Feedback that changes any of these behaviours should be reflected in this
document first, then in the code.

---

## 21. Code map and tests

### 21.1 Files

| File | Responsibility |
|---|---|
| `data/auth/CookieStore.kt` | Host-keyed headers, login capture, response merge, legacy migration, `connected` and persisted `needsReconnect` flows |
| `data/auth/CookieHeader.kt` | `mergeCookieHeader`: name/value merge, rotation, deletion |
| `data/auth/CookieCrypto.kt` | AES-GCM + Android Keystore encryption |
| `data/auth/AmazonSession.kt` | Amazon-host test, API-host allow-list, sign-in/challenge URL and body detection |
| `data/auth/AmazonCookieInterceptor.kt` | Redirect-safe `Cookie` header: target host's header, or none for non-API hosts |
| `data/auth/SessionTrace.kt` | Debug-only names/hosts trace |
| `ui/login/LoginScreen.kt` | `WebView`, capture, post-capture validation state, manual tick, flush |
| `ui/sync/SyncViewModel.kt` | `saveSession` + validation, `sync`, reconnect state, `signOut`, WebView clear |
| `ui/sync/SyncScreen.kt` | Connected/reconnect card, error copy, cooldown |
| `ui/EmbersApp.kt` | Wires login capture/validation to `saveSession`, passes `sessionExpired` |
| `data/kdp/KdpClient.kt` | KDP requests, probe, per-host header, `Set-Cookie` merge, expiry classification |
| `data/author/AuthorCentralClient.kt` | Author Central requests and merge |
| `data/sync/SyncEngine.kt` | Sync order, cooldown, post-capture validation, auxiliary phases |
| `data/net/NetworkGate.kt` | Unmetered gate |
| `res/values/strings.xml` | Reconnect and error copy |

### 21.2 Tests

`app/src/test/kotlin/eu/logophilia/embers/data/kdp/KdpClientParsingTest.kt`
covers:

- CSRF token extraction;
- cookie rotation (replace, not append);
- cookie deletion by `Max-Age=0`;
- cookie deletion by epoch `Expires`;
- sign-in/challenge URL recognition;
- Amazon-host matching, including rejecting `amazon.com.evil.example` and
  `s3.amazonaws.com`;
- the API-host allow-list (`kdpreports.amazon.com` and `author.amazon.com` yes;
  `www.amazon.com`, `kdp.amazon.com`, S3 and third parties no);
- redirect cookie scoping (an API host keeps its header, any other host loses
  it);
- `/ax/claim` detection anywhere in a response's redirect chain;
- sign-in body recognition when the URL alone is not enough.

`CookieStore` itself is not unit-tested because it needs an Android `Context`
and Keystore. It is exercised by the emulator flow in §13.

### 21.3 Build and test commands

```sh
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew testDebugUnitTest
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew lintDebug
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew assembleDebug
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew assembleRelease
```

Install the debug build:

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Appendix A — debug trace format

All lines use tag `EmbersSession` and level `I`.

| Line | Meaning |
|---|---|
| `webview start host=… path=…` | A page load began |
| `webview done host=… path=…` | A page load finished |
| `capture hosts=[…] kdp=…` | Automatic capture found a plausible header; lists hosts and KDP cookie names. The probe follows. |
| `capture manual hosts=[…] kdp=…` | Manual tick capture found a plausible header; the probe follows |
| `login host=… names=…` | A captured header was stored |
| `probe host=… path=… code=…` | The post-capture validation GET result |
| `royalties page host=… path=… code=…` | The royalties page request result |
| `royalties page has no csrf token signIn=…` | Page was HTML but not the expected shell; `signIn` says whether it looked like Amazon's sign-in page |
| `cookies host=… changed=… names=…` | A response changed that host's cookie values/names; names only |
| `jar diff host=… changed=…` | Stored headers differ from the WebView jar on those cookie names; values never logged |
| `request error host=… path=… type=… message=…` | An OkHttp request failed before a response |
| `skip cookies from challenge host=… path=…` | A challenge page's `Set-Cookie` was ignored |
| `author skip cookies host=… path=…` | Same, from Author Central |
| `report request grain=… start=… end=…` | A report workbook request began |
| `hop method=… host=… path=… code=… location=… cookie=… setCookies=…` | Debug trace of a report POST, sign-in or claim redirect hop; cookie names and Set-Cookie Domain attributes only |
| `claim hop detected grain=… retrying report POST` | `/ax/claim` appeared in the redirect chain; the original POST is retried once |
| `claim bounce host=… path=… kdp=… www=…` | A `/ax/claim` bounce survived the retry; cookie names only |
| `claim hop detected; refreshing session in WebView` | `ClaimRequired`: opening the automatic WebView refresh and resuming the sync after capture |
| `download html host=… path=… code=… type=… signIn=… claimHop=… prefix=…` | The report POST returned HTML; shows how it was classified |
| `json html host=… path=… code=… type=… signIn=…` | A JSON endpoint returned HTML |
| `author html host=… path=… code=… signIn=…` | Author Central returned HTML; `signIn` classifies it |
| `author sign-in host=… path=… code=…` | The Author Central page itself looked like sign-in |
| `session expired: keeping cookies, asking to reconnect` | The UI was put into the reconnect state |
| `cookies cleared` | Disconnect cleared the store |

Values are never printed. `names` is a sorted, de-duplicated list of cookie
names.

---

## Appendix B — glossary

| Term | Meaning |
|---|---|
| **Session** | Amazon's server-side record identified by `session-id` and the auth token cookies. |
| **Cookie header** | The `name=value; name=value` string sent in the `Cookie` request header. |
| **`Set-Cookie`** | The response header Amazon uses to add, rotate or delete a cookie. |
| **Host-aware store** | One cookie header per host, instead of one flat string for all hosts. |
| **Capture** | Reading the `WebView` cookie jar after the reports page loads. |
| **Reconnect** | Opening the `WebView` again without clearing the stored or `WebView` cookies. |
| **Disconnect** | Explicitly clearing the stored headers and the `WebView` jar. |
| **`SessionExpired`** | Amazon showed a sign-in/challenge page, or refused a JSON call with 401/403. |
| **`UnexpectedPage`** | Amazon returned HTML that is not a sign-in page; transient, not an expiry. |
| **Device trust** | Amazon's recognition of a device via cookies such as `ubid-main`, `sst-main` and `sso-state-main`. |
| **`TEMP TEST`** | A test-only value that must be restored before a release; active development uses the 1-minute cooldown per `AGENTS.md`. |
