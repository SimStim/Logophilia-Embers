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

- [ ] **Full archive rebuild.** Estimate JSON is replayed automatically when the
  database is missing a month, but the archived order workbooks are not yet
  re-ingested. Add a rebuild path that replays `files/kdp/orders/*` in range order
  when the activity tables are empty, then re-runs the estimate import.

- [ ] **Marketplace-level estimates.** `POST /reports/royalties/marketplaceOverviewV2`
  returns native and base-currency totals per marketplace. A future Detail
  breakdown could store that alongside `summary_currency`; the carousel does not
  need it.
