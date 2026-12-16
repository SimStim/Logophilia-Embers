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

- [ ] **Full archive rebuild.** Estimate and marketplace JSON is replayed
  automatically when the database is missing a month, but the archived order
  workbooks are not yet re-ingested. Add a rebuild path that replays
  `files/kdp/orders/*` in range order when the activity tables are empty, then
  re-runs the estimate import.

- [ ] **Daily converted royalties (only if a daily view is added).** The sync
  fetches the royalties page's monthly aggregates only: `marketplaceOverviewV2`,
  `table/titles`, and `table/titles` filtered once per storefront for native
  per-title amounts. The page's daily endpoints (`marketplaceHistogramV2` for
  per-marketplace, `chart/tooltip/titles` for per-title) return a whole month of
  days in one request but are not fetched. Adding them would need a day-grain
  table alongside `marketplace_estimate_month` and `royalty_estimate_month`. No
  current view needs this; the daily `activity_day` / `royalty_day` tables are
  native and order-only. See ARCHITECTURE.md §2.9 and §3.4.

- [ ] **User-agent alignment experiment (login).** The `WebView` sends Android's
  UA and OkHttp sends desktop Chrome. The mismatch has worked live, so it is not
  part of the 0.0.3 login work. A separate change should capture the `WebView` UA
  and use it in OkHttp (or set the `WebView` to the desktop UA), then run a live
  login plus a 24-hour persistence test. Roll back if the login layout, the
  redirect chain or the session lifetime regresses. See `LOGIN.md` §19.3.

- [ ] **Restore the production sync cooldown before release.**
  `SyncEngine.MIN_INTERVAL_MS` is `60_000L` with a `TEMP TEST` comment for the
  0.0.3 login testing. Restore `60L * 60L * 1000L` and rebuild the release APK
  before cutting a version. See `LOGIN.md` §17.3.
