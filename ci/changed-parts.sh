#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Says which of the two products a change can affect, so that CI runs only the
# checks that are needed (D-034): widget=true|false, app=true|false, and
# copies=true|false for the files of the widget that the app has copies of.
#
# Usage:  sh ci/changed-parts.sh <commit before> [<commit after>]
#         sh ci/changed-parts.sh --files < list-of-paths
# When the change cannot be found out, everything counts as changed. A path that
# nobody thought of here also counts for both products: too many checks are
# better than too few.

set -eu

parts() {
    widget=false
    app=false
    copies=false
    while IFS= read -r path; do
        case "$path" in
            '') ;;
            # The app's texts and test data come from these files of the widget.
            # Its own quick job compares them (android.yml, "core"), and a new
            # copy lies in android/, so the test phones are not needed for them.
            contents/ui/feedparser.js | translate/*.po | ci/test-parser.py)
                widget=true
                copies=true
                ;;
            contents/* | translate/* | metadata.json | icon.png) widget=true ;;
            # The app takes its version number from the widget's script.
            ci/build-version.sh | ci/changed-parts.sh | ci/test-changed-parts.sh)
                widget=true
                app=true
                ;;
            # They only publish; ci/test-release.py runs with every change.
            ci/release.py | ci/test-release.py | .github/workflows/release.yml) ;;
            ci/*) widget=true ;;
            .github/workflows/ci.yml) widget=true ;;
            .github/workflows/android*.yml) app=true ;;
            # Shown to people only; the build reads the other text files in android/.
            android/AGENTS.md | android/CLAUDE.md | android/README.md | android/RELEASE.md | android/TEST_BUILD.md) ;;
            android/*) app=true ;;
            docs/* | README.md | AGENTS.md | CLAUDE.md | CONTRIBUTING.md) ;;
            .github/ISSUE_TEMPLATE/* | .github/PULL_REQUEST_TEMPLATE.md) ;;
            *)
                widget=true
                app=true
                ;;
        esac
    done
    echo "widget=$widget"
    echo "app=$app"
    echo "copies=$copies"
}

if [ "${1:-}" = --files ]; then
    parts
    exit
fi

cd "$(dirname "$0")/.."
# core.quotePath=false: a name with other letters stays one that "case" knows.
# --no-renames: a moved file counts at its old place, too.
if [ -n "${1:-}" ] && files=$(git -c core.quotePath=false diff --name-only --no-renames "$1" "${2:-HEAD}" --); then
    echo "$files" | parts
else
    echo "changed-parts.sh: the change is not known, so everything is checked" >&2
    echo "widget=true"
    echo "app=true"
    echo "copies=true"
fi
