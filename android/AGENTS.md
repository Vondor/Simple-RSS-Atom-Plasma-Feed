# AGENTS.md for the Android app

Read the repository's [`AGENTS.md`](../AGENTS.md) first. It applies here too; this file adds what differs for the folder `android/`. The Plasma widget is the main product of this repository: **work on the app never changes the widget's files, version, tags, releases or required checks** (D-026).

## What this is

An Android copy, 1:1, of the Plasma widget, as a home screen widget with a small app around it. Name "Simple RSS Feed" (D-027), stage **Alpha**. Published on Google Play and GitHub; it stays ready for F-Droid.

When the two disagree about how a feed is read, sorted, hidden or searched, the widget's `contents/ui/feedparser.js` is right. Tests use its real output, not expectations written by hand.

## Hard rules for the app

1. **No non-free library**: no Google Play Services, Firebase, ads, analytics or crash reporting.
2. Every dependency is in [`THIRD_PARTY.md`](THIRD_PARTY.md) with its version and licence. Adding one is a human gate.
3. The app connects only to the feeds in its list and where they redirect to. No feed address is written to a log.
4. Feeds and settings stay on the phone: Android's cloud backup and device transfer are off for them.
5. Feed text is untrusted and shown as plain text. Only `http` and `https` links open.
6. The application id is a human gate and can never change after the first upload to Google Play.
7. Signing keys belong to the owner and are never in the repository, a log or a chat.

## Differences from the Plasma widget

| Plasma | Android |
|---|---|
| Search is typed into the widget | A home screen widget takes no typed text; the search field opens the full list with the keyboard |
| Refresh every 1 to 1440 minutes | 15 to 1440 minutes, and Android may delay it; there is a refresh button |
| Failure reasons in a tooltip | Failure reasons in a small window after a tap |
| Articles in memory only | The last good articles of each feed are stored, because Android ends apps in the background |

## Technology

Kotlin; Jetpack Compose for the app, Glance for the home screen widget. All feed logic is in `core/`, plain Kotlin without Android classes, so it runs and is tested without the Android SDK. Minimum Android 9 (API 28).

## Versions

`0.YYMMDD.N` until the owner declares the first stable version, from git like the widget's (D-025). App tags start with `android-v`, so they never start the widget's release (`v*`).
