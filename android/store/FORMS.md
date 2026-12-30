# Google Play forms: draft answers

**Drafts. Nothing has been submitted.** The owner checks and sends them. Google's help was read on 2026-12-29; the forms in Play Console count if they differ. Paths are relative to `android/`; `…` stands for `app/src/main/kotlin/io/github/vondor/simplerssfeed`, `core/…` for `core/src/main/kotlin/io/github/vondor/simplerssfeed/core`.

## Store listing

| Field | Draft |
|---|---|
| Texts and pictures | `fastlane/metadata/android/`; `store/make-images.py` draws the pictures |
| Default language | English (United Kingdom), en-GB; German (de-DE) is added as a translation |
| App or game, price | App, free |
| Category | "Tools". **Not "News & Magazines"**, see "News" below |
| Contact | dev@serpentsoftware.de |
| Privacy policy | `https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/blob/main/android/store/PRIVACY.md`. Keep the file at this path: Play Console points to it. **Before a public release** Google also wants it inside the app, clearly labelled as a privacy policy and with a contact; the app's text under "About" → "Privacy" (`…/ui/AboutScreens.kt`) has neither yet |

## Data safety

[Google's help](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en). "Collect" means sending data from the app off the phone, also by a library; "share" means passing collected data on to a third party.

| Question | Draft | Where the code shows it |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No**, see the note | The only connections are feed requests: `core/…/net/FeedLoader.kt`, `FeedRequest.kt`. They send the feed's address and fixed headers, no data about the user. No analytics, ad or crash library: `THIRD_PARTY.md`, `gradle/approved-dependencies.txt` |
| Is all collected data encrypted in transit? | Not asked after "No". **If the answer above became "Yes", this one would be "No"**: feeds may use `http://` | `app/src/main/res/xml/network_security_config.xml` |
| Can users request deletion? | Not asked after "No". Everything is on the phone and goes with the widget or the app | `…/data/WidgetStore.kt` (`remove`), `…/widget/RssWidget.kt` (`onDeleted`) |

**Note, for the data protection check.** A feed's server necessarily sees the phone's IP address. Google asks to declare IP addresses "based on their particular usage", for example when they are used to find a location. The app does not use or read the IP address, and its maker receives nothing. The request goes to a server that the user chose. This is why the draft says "No". It is our reading; Google's help does not name feed readers. The one server the user did not choose is that of the first feed, kde.org.

Google's exemption for actions the user starts covers sharing, not collecting. The "No" therefore rests on the request holding no data about the user. A feed address with a personal key is the weak point: the app sends it, but only to the server that issued it, or to where that server redirects.

**No library may connect on its own.** One that the app uses would ask Google Play services for an emoji font when the app starts. The app switches this off, and `tools/check-apk.sh` checks every build for it.

What stays on the phone does not count as collected: titles, feed addresses, hidden words, last articles (`…/data/StoredFormat.kt`) and the language (`…/language/Languages.kt`). Backup is off: `app/src/main/AndroidManifest.xml` (`allowBackup`), `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml`.

**Checked for data protection on 2026-12-30** (by Claude, not legal advice): the "No" is defensible, not certain. An app that is only in the internal test does not need this form. Before a public release, someone qualified should confirm the "No", the preset feed's legal basis, and whether a postal address is needed.

## Content rating

Google's help says how to [fill in the questionnaire](https://support.google.com/googleplay/android-developer/answer/9859655?hl=en) but does not print its questions. The topics below are those of its [questionnaire help](https://support.google.com/googleplay/android-developer/topic/6181287?hl=en); the exact wording appears only in Play Console.

It first asks for an email address (the contact above) and a category: the one for apps that are neither a game nor a social network.

| Topic | Draft | Why |
|---|---|---|
| Violence, sexual material, offensive language, drugs, alcohol, gambling, Nazi symbols, criminal instruction | No | The app brings no such content. The invented examples are in `app/src/main/res/values/widget.xml`; the first feed holds a software project's announcements (`core/…/model/WidgetSettings.kt`) |
| Online interaction or content exchange; social network, forum, user content | No | Users cannot write to each other or publish anything; the app only loads feeds |
| Shows the user's location to others | No | No location permission in `app/src/main/AndroidManifest.xml` |
| Digital purchases | No | No billing library in `THIRD_PARTY.md` |

If a question asks about content from the internet that is not part of the app, answer **Yes** and say: "The app shows titles from feeds whose addresses the user enters. We do not choose or check them. Articles open in the user's browser."

## Other declarations under "App content"

The questions are in Google's [list of declarations](https://developers.google.com/android-publisher/app-store-review/policy-declarations).

| Declaration | Draft | Why |
|---|---|---|
| Ads | No | No ad library in `THIRD_PARTY.md` |
| Sign-in details / restricted parts | No part is restricted | There is no account |
| Advertising ID | Not used | No `AD_ID` permission in the merged manifest of the release build |
| [Target audience](https://support.google.com/googleplay/android-developer/answer/9867159?hl=en) | 13 to 15, 16 to 17, and 18 and over; do not restrict minors | A general tool, not made for children, and the feeds are the user's choice. Google counts 12 and under as children in most countries, 13 to 17 in some |
| [Health](https://support.google.com/googleplay/android-developer/answer/14738291) | No health features | Every app has to answer |
| [Financial features](https://support.google.com/googleplay/android-developer/answer/13849271?hl=en) | No financial features | Every app has to answer |
| Government app | No | |
| News | Not a news app, see below | |
| [Foreground services](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en) | No type to declare | WorkManager brings the permission `FOREGROUND_SERVICE`, but no type. The app uses it only before Android 12: `…/work/RefreshScheduler.kt`, `RefreshWorker.kt` |

**News.** Google's [news rules](https://support.google.com/googleplay/android-developer/answer/10523915?hl=en) cover apps, also aggregators, that are in the category "News & Magazines" or call themselves "news" in title, icon, developer name or description. They then need contact details of a publisher and more. So the store texts say "articles" and "feeds", never "news" or "Nachrichten". Keep it that way.

Two texts in the app do use the word. Keep both out of screenshots:

- the start page without a widget: "Put your news on the home screen" / "Hol deine Nachrichten auf den Startbildschirm" (`app_start_heading`)
- the example in the phone's list of widgets: "Morning news" / "Nachrichten am Morgen" (`widget_preview_title`)

**Permissions in the release build:** `INTERNET` from the app; `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` and `FOREGROUND_SERVICE` from WorkManager, for refreshing on time. None of them asks the user.

## Tester instructions

For the closed test. A personal developer account made after 13 November 2023 needs at least [12 testers who stay opted in for 14 days in a row](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en).

> Thank you for testing Simple RSS Feed. You need a phone or tablet with Android 9 or newer.
>
> 1. Install the app through the test link and stay in the test for at least 14 days.
> 2. Open it and tap "Add the widget". If nothing happens, hold an empty spot on the home screen, choose Widgets, then Simple RSS Feed.
> 3. After a moment you should see articles. Tap one: it opens in your browser.
> 4. Open the settings with the button with two sliders on the widget. Add a feed, for example `https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/releases.atom`, or one you like. Go back: both feeds stand in one list, newest first.
> 5. Tap the search field and type a word from a title.
> 6. In the settings, hide a word that appears in a title. Those articles disappear.
> 7. Add `https://example.org` as a feed. The widget says that a feed could not be loaded; tap that line to see why. Then remove the feed.
> 8. Switch on flight mode and tap the refresh button. The old articles stay.
> 9. Make the widget larger and smaller, and add a second one with other feeds.
> 10. Use it as you like for two weeks. Does it keep refreshing? Android may do so later than you set.
>
> Tell us what did not work or was hard to understand, with your phone's model and Android version. Leave out private feed addresses, also in screenshots.

Testers can write to dev@serpentsoftware.de; GitHub issues are public. Collect the answers: Google asks for a summary of the feedback, and what was changed because of it, before the app may be published.

For Google's own review: no login. Steps 2 and 3 show the whole app; it does nothing without a widget.

## Phone screenshots

English is there; German is still missing. Taken from the real app on 30 December 2026, in `fastlane/metadata/android/<language>/images/phoneScreenshots/` as `1.png`, `2.png` and so on; they are shown in that order. Take new ones when the app looks different. Google takes [2 to 8](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en), PNG or JPEG, 9:16, each side 320 to 3,840 pixels, up to 8 MB. They show invented feeds, no real publisher's name and no status bar. Leave out the two texts named under "News".

1. Home screen with the widget: title, search field, several articles from two or three feeds.
2. The full list in the app.
3. Search with a word and its results.
4. Settings: title, interval, feeds, hidden words.
5. Home screen with two widgets, dark.
6. The start page with two widgets and "Add another widget".

## F-Droid

**Open point.** F-Droid's tool (fdroidserver 2.4.6, `update.py`) looks for `fastlane/metadata/android/` only at the root of the repository or in `src/<build flavour>/` there. Ours is in `android/`, so F-Droid would not find these texts and pictures. To be solved before the app goes there, for example by putting them into F-Droid's own data collection.
