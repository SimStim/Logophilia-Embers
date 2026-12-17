# TODO

## Future work

- [ ] **Multi-locale KDP endpoints.** The report POST and the login URL are
  hard-coded to `en_US` / `kdpreports.amazon.com`
  (`KdpClient.ENDPOINT`, `LoginScreen.REPORTS_URL`). This only works for the
  US KDP reports site. Supporting other Amazon marketplaces needs a discovered
  locale/host mapping and a fallback to `en_US`; do not guess a locale from the
  device.

- [ ] **Revisit non-KDP / empty-account detection if Amazon exposes a reliable
  signal.** KDP shares the Amazon login, and a valid Amazon shopping account can
  enter KDP and receive an empty KDP profile. "Never published anything" is
  therefore indistinguishable from "KDP author with no sales in the synced
  range". The app deliberately does not claim a missing KDP account; it shows a
  connected-but-empty state instead. An HTTP 401/403 from the report endpoint is
  treated as an unambiguous refusal (`KdpException.NotAuthorized`).

- [ ] **Full archive rebuild.** Estimate, marketplace and daily-marketplace JSON
  are replayed automatically when the database is missing a month or day, but the
  archived order workbooks are not yet re-ingested. Add a rebuild path that
  replays `files/kdp/orders/*` in range order when the activity tables are empty,
  then re-runs the estimate import.

- [ ] **User-agent alignment experiment (login).** The `WebView` sends Android's
  UA and OkHttp sends desktop Chrome. The mismatch has worked live, so it is not
  part of the 0.0.3 login work. A separate change should capture the `WebView` UA
  and use it in OkHttp (or set the `WebView` to the desktop UA), then run a live
  login plus a 24-hour persistence test. Roll back if the login layout, the
  redirect chain or the session lifetime regresses. See `LOGIN.md` §19.3.

- [ ] **KDP claim hop (`/ax/claim`).** Observed on the emulator 2026-12-16:
  report POST -> `302 www.amazon.com/ap/signin` -> `GET www.amazon.com/ax/claim`
  (Cookie stripped), while both the KDP and `www.amazon.com` headers were
  stored; the `/royalties` probe also bounced there. The candidate fix is now
  implemented: `www.amazon.com` gets only its exact stored header on
  `www.amazon.com` hops, and a report POST whose redirect chain passed through
  `/ax/claim` is retried once. Pending: overnight physical-device verification
  and a full-cycle debug log on the Android 10 emulator (`medium_phone_29`)
  after the 0.0.4 release (does Sync succeed without Reconnect, and what do the
  hop logs show if not?). Evidence is recorded under "Recorded findings"
  below; do not re-derive it.

- [ ] **Low priority: daily native per-title royalty storage.** The daily
  converted per-title data from `chart/tooltip/titles` is already stored in
  `title_estimate_day` and feeds the Month/Ever Visual carousels. The remaining
  monthly-grain fetch is `table/titles` per storefront into
  `title_marketplace_estimate_month`, used only for Month Visual's native
  per-currency lines under the covers (and as a fallback). Its response is a
  monthly aggregate with no daily breakdown, so a daily native table would
  require one-day `table/titles` requests per active storefront per day (see
  `marketplace_estimate_day` for which storefronts were active). That would add
  a new table + migration, parser/ingest/archive support and per-day
  finalized/settlement markers. Database growth is minor (the whole DB is only
  a few MB; daily rows would be thousands, not millions), but full-history
  backfill would add roughly one request per storefront-day (~1,186 on the
  current test account) and steady-state syncs would add per-storefront
  today/yesterday requests, increasing sync time, battery/network use and
  throttling/session risk. Sums of daily values can also differ by rounding
  from KDP's monthly aggregate, so switching the display would change native
  labels slightly. Leave as is unless a future visualization needs daily native
  per-title data.

---

## Recorded findings

Measurements from the 2026-12-15/16 emulator session. Recorded so the
experiments are not repeated.

### KDP claim hop

Observed sequence, in this order, in one logcat capture:

```
download html host=www.amazon.com path=/ax/claim code=200 type=text/html signIn=true
skip cookies from challenge host=www.amazon.com path=/ax/claim
session expired: keeping cookies, asking to reconnect
```

Then, on tapping Reconnect:

```
webview start host=kdpreports.amazon.com path=/reports/orders
webview done  host=kdpreports.amazon.com path=/reports/orders
capture ... kdp=at-main,...,sess-at-main,session-id,...,session-token,...
probe host=kdpreports.amazon.com path=/royalties code=200
capture validation=ok
```

The WebView landed on the reports page directly: no sign-in page, no password.
The capture already carried `at-main`, `sess-at-main`, `session-id` and
`session-token`. So the Amazon account session was alive; only the KDP API's
claim had gone stale. The `/ax/claim` bounce is not proof of an expiry.

Timing on the emulator: a passwordless reconnect at 23:50, successful syncs at
00:01 and 00:05, and the next attempt at 00:06 was bounced to `/ax/claim`
again. That is ~15 minutes, one observation only. The physical-device run
should record, for each reconnect: the time, whether a password was asked, and
the gap since the last successful sync.

Why the client cannot finish the hop: `AmazonCookieInterceptor` /
`scopedCookie` return no header for any host that is not `kdpreports` or
`author`, and `rememberCookies` skips challenge-page `Set-Cookie`. That is the
deliberate redirect-scope rule, so the claim exchange cannot happen.

Emulator observation 2026-12-16 20:39: report POST -> `302 www.amazon.com/ap/signin`
-> `GET www.amazon.com/ax/claim` 200 with `cookie=none`; the claim response set
`session-id`, `session-id-time`, `sp-cdn`, `sst-main`, etc., which were skipped.
The stored `www.amazon.com` header existed (same names as KDP) but was never
sent. The diagnostic `/royalties` probe also ended at `/ax/claim`, and Reconnect
then loaded `/reports/orders` directly (~0.37 s, no password), after which the
probe and report POST succeeded.

Candidate fix (implemented 2026-12-16, awaiting overnight physical-device
verification): let each redirect hop send the exact header stored for that host.
`www.amazon.com` gets only its own exact header (no parent fallback, never the
KDP header); S3/kdp/other hosts still get none. OkHttp does turn a `302` after
`POST` into a `GET`, so `KdpClient.download` closes a response chain that passed
through `/ax/claim` and retries the original report POST once. A second claim
bounce is still `SessionExpired`. Open question from the live test: does
`/ax/claim` return a redirect once it receives its own cookies? Keep the rule
under review until the overnight test confirms it.

### Settlement window size

The steady state settles one day, because `dailySettledThrough` ends every run
at `today - 65`. The 90-day cap only applies to a catch-up. Measured by setting
`sync_state.dailySettledThrough` back and running one sync per case, reading
`lastSyncDurationMs` (each run also fetches today and refreshes the current
month):

| settlement range | duration | delta vs none |
|---|---|---|
| none (steady state) | 13.2 s / 14.5 s | — |
| 1 day | 15.2 s | ~+1.5 s |
| 60 days | 18.5 s | ~+4.5 s |
| 90 days | 16.9 s | ~+3.5 s |

Noise is about ±2 s, so 60 days appearing slower than 90 is noise. Report
generation barely depends on the range: the cost is the job POST, a 5 s poll
cadence and the S3 GET, not the row count. Fewer windows therefore wins for a
given span: 835 days is 10 requests at 90 days and 21 at 40 days. 90 stays.
