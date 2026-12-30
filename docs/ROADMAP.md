# Roadmap

| Milestone | Goal | Stage | Status |
|---|---|---|---|
| 1.5 | Works out of the box on stock Plasma 6: shipped icon, per-instance settings, translations inside the package | released | done |
| 1.6 | Duplicate removal, per-feed timeout, translated fallbacks, stock-distro CI | Gold (1.6.1 on the KDE Store) | done |
| Standards | Repository follows the team's product standard: `AGENTS.md`, decision log, docs, templates, DCO and REUSE checks | | done |
| Parser tests | Feed parsing in `feedparser.js`, tested in CI with synthetic feeds (D-015, #37) | | done |
| Lints | Format and syntax lints in CI: whitespace, JSON/XML, qmlformat style (D-011), shellcheck | | done |
| Releases | Date version numbers `1.YYMMDD.N` (D-012), raised by every merge to `main` as a build number from git (D-025); a tag builds `SimpleRSSFeed-<version>.plasmoid` and `.tar.gz` for the KDE Store | | done |

## Steps table for the current milestone (written by step 0)
| Step | Tier/effort | Needs | Side by side with | Files |
|---|---|---|---|---|
| 0: reserve decision rows, record the merge permission (D-013) | low | Owner merges this PR (it touches `AGENTS.md` 3.2) | none | `docs/DECISIONS.md`, `docs/ROADMAP.md`, `AGENTS.md` |
| 1: issues #8 and #29, link schemes (D-014) | medium | none | none | per issue |
| 2: issue #37, parser tests in CI (D-015) | high | Owner approval, CI change | after 1 | per issue |
| 3: issue #30, parser entities and CDATA (D-016) | high | none | after 2 | per issue |
| 4: issue #31, date formats (D-017) | high | none | after 3 | per issue |
| 5: issue #33, size limits for large feeds (D-018) | medium | none | after 4 | per issue |
| 6: issue #32, failed refresh keeps the list (D-019) | medium | none | after 5 | per issue |
| 7: issue #35, search and settings on first use (D-020) | high | none | after 6 | per issue |
| 8: issue #36, accessibility (D-021) | medium | none | after 7 | per issue |
| 9: issue #34, settings of a reused `Plasmoid.id` (D-022) | high | Owner's choice of the clear-on-removal option; settings storage, owner gate | after 8 | per issue |
| 10: issue #38, cleanups (D-023) | low | Owner merges (workflow change is a CI gate) | docs any time; workflow after step 9 | per issue |

## Android app (D-026)
A 1:1 Android version of the widget, stage Alpha. One pull request per step.

| Step | What | Status |
|---|---|---|
| A1 | Folder, rules, licence, dependency list | this PR |
| A2 | Build, version number, automatic checks, emulator | open |
| A3 | Feed reading, checked against `feedparser.js` | open |
| A4 | Hidden words, duplicates, order, search | open |
| A5 | Loading feeds | done |
| A6 | Storage per widget | done |
| A7 | Trial: long list in a home screen widget | done |
| A8 | Refresh in the background | done |
| A9 | Home screen widget | done |
| A10 | Full list with search | done |
| A11 | Settings page | done |
| A12 | Start page and About | done |
| A13 | Four languages | done |
| A14 | Accessibility | done |
| A15 | Whole-app test, test version | in progress |
| A16 | One release workflow for widget and app (D-033), F-Droid readiness | in progress |
| A17 | Store texts and handover | open |

Later, in this order. The owner decided on GitHub and Google Play first, F-Droid after them; nothing here is started.

- **Google Play by hand.** Needs the owner's developer account and testers. The first upload has to be made by hand.
- **Automatic upload to Google Play** as a further job of the release workflow: a beta goes to a testing track, "stable" promotes the same version to production. Needs the first upload by hand; a service account that may only release this app, made by the owner and stored in a protected environment like the release key; the bundle (`.aab`) signed in the job that has the key and never uploaded to the run, whose files are public. A new action or library for it needs the usual licence and safety check.
- **Sign-up for testers:** a link and a QR code in the README to a group that Google Play lets into the test. Makes sense once the app is in the Play Console.
- **F-Droid.** Its [inclusion policy](https://www.f-droid.org/en/docs/Inclusion_Policy/) generally wants six months of public development first. The draft is `android/fdroid/`.
- Not IzzyOnDroid: its [rules](https://izzyondroid.org/docs/general/AppInclusionPolicy/) refuse apps with AI-written code.

## User Sprints
<!-- one block per Sprint (testers, dates), then one line per kept item with a blank line between items, so parallel steps setting their own status never touch neighbouring lines -->

None so far.
