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
| A5 | Loading feeds | open |
| A6 | Storage per widget | open |
| A7 | Trial: long list in a home screen widget | open |
| A8 | Refresh in the background | open |
| A9 | Home screen widget | open |
| A10 | Full list with search | open |
| A11 | Settings page | open |
| A12 | Start page and About | open |
| A13 | Four languages | open |
| A14 | Accessibility | open |
| A15 | Whole-app test, test version | open |
| A16 | Signed release, F-Droid readiness | open |
| A17 | Store texts and handover | open |
| A18 | Plasma widget: mention the app on its About page and in the README, once the app can be downloaded | open |

## User Sprints
<!-- one block per Sprint (testers, dates), then one line per kept item with a blank line between items, so parallel steps setting their own status never touch neighbouring lines -->

None so far.
