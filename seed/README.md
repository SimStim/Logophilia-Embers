# Seed data (local only)

Drop the KDP exports you download here. This folder is for **development and
parser validation** — the files are never committed (see `.gitignore`: `*.csv`,
`*.xlsx`) and never shipped inside the APK. The real app seeds itself through
the in-app "Import report" file picker.

Suggested names:

- `orders-lifetime.xlsx` (or `.csv`)
- `kenp-lifetime.xlsx` (or `.csv`)

Notes for whoever picks this up next:

- These files contain business-sensitive sales data. Do not paste their contents
  into issues, commits, or chat logs without redacting.
- Keep the original export untouched; if a file needs re-downloading, replace it
  rather than editing it by hand.
- Record in `PLAN.md` / commit message which date range and marketplace filter
  the export used, since "lifetime" is whatever Amazon decides it means.
