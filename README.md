# Following Only

Android app that keeps the X app on its Following tab: an accessibility service, scoped to `com.twitter.android`,
presses Following whenever X's home shows For you. Built by Keel for Ari (keel-chat #general, 2026-12-15).

- `app/src/main/.../Tabs.kt`: finds the For you / Following pair near the top of X's screen and decides when to press.
  Unit tests in `app/src/test`.
- Fails open: if pressing Following doesn't stick after 4 tries in 10 s, it leaves X alone for a minute. It never covers
  or blocks anything, so X always stays usable. No gesture permission: it only presses X's own Following button.
  The Keel store asks Ari before each update and refuses one that adds a permission (Ari, 2026-12-15, "Do both").
  or blocks anything, so X always stays usable. Misses and errors go to the in-app log (tab labels only, no posts).
- `fixture/`: a stand-in for X's home screen (package `com.twitter.android`) for the emulator test `ci/e2e.sh`. Never published.
- Release: GitHub Actions builds an unsigned APK; `publish.sh` signs it on the box (key in `/root/.config/following-only`)
  and publishes to the Keel app store with `app-download`.

## Failure recovery
- X changes its tab labels or layout: the service stops pressing (fails open); the log shows "For you without Following"
  lines with the row's labels, which say what changed. Fix the matcher in Tabs.kt and publish.
- No internet permission, no server, no data kept beyond the local log (200 lines).
