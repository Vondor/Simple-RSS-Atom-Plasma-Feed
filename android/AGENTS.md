# AGENTS.md for the Android app

Read the repository's [`AGENTS.md`](../AGENTS.md) first. It applies here too; this file adds what differs for the folder `android/`. The Plasma widget is the main product of this repository: **work on the app never changes the widget's files, version, tags, releases or required checks** (D-026).

## What this is

An Android copy, 1:1, of the Plasma widget, as a home screen widget with a small app around it. Name "Simple RSS Feed" (D-027), stage **Alpha**. It goes to GitHub and to Google Play's internal test; it stays ready for F-Droid.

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
| "Show the search field" off leaves no search | Off, the home screen widget has more room for articles; the full list in the app keeps its search |
| Refresh every 1 to 1440 minutes | 15 to 1440 minutes, and Android may delay it; there is a refresh button |
| Below 250 x 250 pixels only the icon | Below about 3 x 2 cells (180 x 110 dp) only the icon, with the title below it when one is set. A low widget leaves out the search field, and a very low one all but one line above the articles |
| Failure reasons in a tooltip | Failure reasons in a small window after a tap |
| All articles in one list, however long | The same up to Android 14. From Android 15 on, a very long list has pages with "Newer" and "Older" below it, see "Very long lists" |
| Articles in memory only | The last good articles of each feed are stored, because Android ends apps in the background |

## Technology

Kotlin; Jetpack Compose for the app, Android's own `RemoteViews` for the home screen widget: Glance builds and sends every article at once and so cannot show a very long list (see "Very long lists"). All feed logic is in `core/`, plain Kotlin without Android classes, so it runs and is tested without the Android SDK. Minimum Android 9 (API 28).

## The home screen widget

`WidgetFrame` builds everything but the articles, `WidgetForm` says what fits a size. Title, search field and "Last Updated" are small layouts of their own; the first one there is stands beside the buttons, so a missing one leaves no gap. The colours in `widget_colors.xml` are the ones of `ui/Theme.kt`, and a test compares them.

Android shows the first, empty layout in all widgets for a moment when the app switches one of its parts on or off. WorkManager does so with the first work after installing, so the very first widget can flash once. The phone tests keep one far-off work for this reason (`SteadyWidgets`).

The phone's list of widgets shows `widget_preview_image.xml` up to Android 11 and `widget_preview.xml` from Android 12 on; from Android 15 on `WidgetPreview` also hands the latter over, as home screens prefer that.

## Accessibility

- **Colours** are the fixed ones of `ui/Theme.kt`, never Android's dynamic colours from the wallpaper: only so `ColorsTest` and `WidgetColorsTest` can vouch for the contrast, 4.5:1 for text and 3:1 for the frames of fields and the focus.
- **Large text** (`LARGE_TEXT`, above 1.3 times the normal size): no line limit on a page, and the buttons beside a field go below it. In the widget, titles of articles get all their lines and its own title up to six; a widget too low for that shows one line above the list. The full list in the app always has the whole title.
- **Screen readers:** a message that appears later goes into `Announced`, which has to be on the page before the message. Android has no reliable way to announce anything from a home screen widget; its refresh sign only has a name.
- **Keyboard:** what can be pressed gets its focus ring from the theme (`ripple()`), and in the widget from `drawable/widget_touch.xml`. Text without a button near it needs `reachable` or `scrolledByKeys`, or nobody can scroll to it without touching the screen.

## Languages

English, German, Klingon (`tlh`) and Quenya (`qya`); `language/AppLanguage.kt` lists them, `language/Languages.kt` keeps the choice and gives out the texts. A phone in any other language shows English. From Android 13 on Android stores the choice (`LocaleManager`), before that the app does.

- **Texts outside a window** (widget, notification, toast) come from `Languages.texts(context)`, never from the application context. A new window calls `showIn` in `attachBaseContext`.
- **A home screen reads `@string` in a widget's layout in the phone's language**, not in the app's. So `WidgetFrame` and `WidgetPreview` set every text and every name for a screen reader themselves; the layout's own ones only show until the first update.
- **Dates and times** go through `ShownTimes`, which follows the phone's region.
- Another language of the phone, or another choice in its settings, reaches `RssWidget` as `LOCALE_CHANGED`.

**To add or change a text:** write the English one into `res/values/`, then run `python3 android/tools/po-to-strings.py`. It takes the translation from `translate/*.po` when the Plasma widget has the same text (a colon at its end does not matter) and says which languages still miss one. Write those into `values-de/`, `values-b+tlh/` and `values-b+qya/strings_app.xml`, or list the text in `tools/stays-english.txt`. German is always translated, with "du" and the widget's words. Never edit a `strings_generated.xml`. CI runs the script with `--check`, also when a `.po` file changes.

Klingon and Quenya are drafts that no speaker has checked. Android has no plural rules for them and always takes `other`, so a singular cannot be told apart there.

## Refreshing

`RefreshScheduler` gives every widget two works in WorkManager, named after its number: one at once (new widget, refresh button, changed settings) and one that repeats in the widget's interval; each refresh at once starts the interval anew.

**The repeating one must ask for a network** (`NetworkType.CONNECTED`). Without that, WorkManager starts it inside the sleeping app as soon as its time comes, and newer Android versions cut a sleeping app off, so all feeds failed at the same moment. Only a job that asked for a network may use one then. The one at once asks for it only if there is a network when it is planned: a tap on the button must end with an answer, also without one. If that network goes away meanwhile, the refresh waits for the next one. Android's meaning of a network here is one it found to work, so planned refreshes also wait in a network without internet. When a planned refresh reaches no feed at all, it is tried twice more before the widget says so.

`log/RefreshLog` notes every refresh for the user, under About, "Refresh log": in English, at most 100,000 characters, never sent by the app, and without feed addresses or anything a server sent. What is noted there is listed in `store/PRIVACY.md`; keep the two in step.

A refresh at once is "expedited", so it also runs while Android saves battery. Before Android 12 that needs a notification, so there it is expedited only while the phone saves battery or data. Android limits how much expedited work an app may do; beyond that it runs as ordinary work.

## Very long lists

The widget promises all articles, up to 2,000 (20 feeds with 100 each). What Android does, read in its source for Android 9, 14, 15 and 16 and in Glance 1.2.0:

- **Glance's `LazyColumn`** builds every row first. From Android 12L on it puts all of them into one update; a transfer holds about 1 MB, shared with everything else the process receives at that moment. Up to Android 12 it keeps the rows in memory only.
- **`RemoteViewsService`** gives the home screen one row at a time, up to Android 14. Android 15 and 16 contain a switch that turns it into one update as well, and then leaves out every row beyond 800,000 bytes without an error. Since the second edition of Android 16 (36.1) that update goes out after `updateAppWidget` has returned, with rows it may still have from before, and `notifyAppWidgetViewDataChanged` sends the widget's previous frame again: the widget jumped back to its old time and title.

So the widget uses `RemoteViewsService` up to Android 14. From Android 15 on it puts the rows into the update itself and never calls `notifyAppWidgetViewDataChanged`; a list that is too long is split into pages of about 200,000 bytes (`WidgetPages`), because one update can hold the page twice, for the upright and the lying phone. `LongListTest` reads lists of 10 to 2,000 articles to the end on a phone or emulator; the workflow keeps its times and pictures.

## Test version

`.github/workflows/android-test-build.yml` builds one after each merge, signed with the owner's test key (GitHub secrets `RSSFEED_TEST_KEYSTORE_BASE64` and `_PASSWORD`). Installing it: `TEST_BUILD.md`.

## Versions

`0.YYMMDD.N` until the owner declares the first stable version, from git like the widget's (D-025). App tags start with `android-v`, so they never start the widget's release (`v*`).

Releases of app and widget come from one workflow, `.github/workflows/release.yml`, which the owner starts by hand and which asks for the product and for beta or stable (rules in `ci/release.py`, D-033). An app beta is built, waits for the owner's approval, is signed, sent to Google Play's internal test (`tools/play-upload.py`) and published on GitHub; "stable" only renames the beta. **An agent never starts this workflow and never approves the environment `android-release`.** A run's files are public, so the APK is there unsigned only; the signed bundle is for Google Play and no phone installs it. The "latest release" always stays the widget's. Steps and key: [`RELEASE.md`](RELEASE.md).
