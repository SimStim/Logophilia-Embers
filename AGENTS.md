# AGENTS.md — session orientation

Read this first, then `README.md` and `TODO.md`. For any sign-in, cookie or
session work, read `LOGIN.md`. Use the relevant sections of `ARCHITECTURE.md`
as reference; it is long, so search it rather than reading it whole.

## Authority order

Highest first. When two levels disagree, the higher one wins.

1. **What the user says.** The current request is the requirement. It outranks
   this file, every other document, and the current code. If it would break a
   hard safety rule (never store the password, never commit secrets) or risk
   data loss, say so before acting; otherwise follow it. The user also knows
   facts about the product and the account that no file records.
2. **The code and its tests are ground truth for current behaviour.** Docs are
   not. Before changing, fixing or describing behaviour, read the relevant
   Kotlin and the tests that cover it. If prose contradicts the code, trust the
   code, and treat the prose as a stale-doc bug to correct in the same change.
3. **The documentation** (`README.md`, `ARCHITECTURE.md`, `LOGIN.md`,
   `TODO.md`) records intent, protocol and history. It is for orientation and
   rationale, never a substitute for reading the implementation. Dated entries
   in `ARCHITECTURE.md`'s session log describe what was true when written; do
   not rewrite them as if the change had always existed.

In short: **whatever the user says, then the code, then the docs.** Never
implement a behaviour only because a document says it exists; verify it in the
code first. Prose drifts, code does not.

## Non-negotiables

- **Versions:** do not change `versionCode` or `versionName` unless the user
  explicitly asks to cut a release.
- **Secrets:** never store, log or commit the Amazon password, session cookies,
  keystores, `keystore.properties` or sales data. Files under
  `app/src/test/resources/seed/` are local fixtures and stay git-ignored.
- **Battery:** no background sync, polling, workers, foreground services or
  long-lived connections. Network work happens only during a manual sync, and
  only over an unmetered connection.
- **Active development:** while working on the app outside a release cut, set
  the sync cooldown to **1 minute** instead of the production 10 minutes.
  Update `SyncEngine.MIN_INTERVAL_MS` (and keep the `sync_exit_timeout` string in
  `strings.xml` consistent); restore the production 10-minute value only when
  wrapping a release on direct instruction.
- **Emulator:** the emulator is shared with the user and its data is precious.
  Leave it running between edits. Do not uninstall the app or wipe its data;
  `connectedDebugAndroidTest` uninstalls it, so back up first.
- **Scope:** keep changes consistent with the surrounding code's structure,
  naming and style. Prefer the smallest change that satisfies the request.

## Build and test

The system Java has no compiler; point `JAVA_HOME` at Android Studio's JDK:

```sh
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew :app:assembleDebug
JAVA_HOME=/home/Ed/Android/studio/jbr ./gradlew :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Use `adb -s emulator-5554 ...` when more than one device is attached. After a
behaviour change, verify on the emulator when the change is visible, and say
what was and was not checked.

## Keeping docs honest

- If a change alters behaviour, update the document that describes it. Add a
  dated entry to `ARCHITECTURE.md`'s session log for non-trivial changes.
- If you find documentation that contradicts the code, fix the documentation
  and mention it in your response. Do not "fix" working code to match stale
  prose.
- If the user states a fact that contradicts the docs, update the docs.
