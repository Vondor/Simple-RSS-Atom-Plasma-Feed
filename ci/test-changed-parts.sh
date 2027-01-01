#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Checks ci/changed-parts.sh with lists of paths and with real commits.
#
# Usage:  sh ci/test-changed-parts.sh

set -eu
cd "$(dirname "$0")/.."
bad=0

check() { # <what> <expected widget> <expected app> <expected copies> <what the script said>
    if [ "$5" = "widget=$2
app=$3
copies=$4" ]; then
        echo "ok: $1"
    else
        echo "WRONG: $1: expected $2 $3 $4, got: $5"
        bad=1
    fi
}
files() { # <expected widget> <expected app> <expected copies> <path>...
    widget=$1
    app=$2
    copies=$3
    shift 3
    check "$*" "$widget" "$app" "$copies" "$(printf '%s\n' "$@" | sh ci/changed-parts.sh --files)"
}

files true false false contents/ui/main.qml
files true false true translate/de.po metadata.json
files true false true contents/ui/feedparser.js
files true false true ci/test-parser.py
files true false false translate/build.sh
files true false false ci/lint.sh
files true false false .github/workflows/ci.yml
files true true false ci/changed-parts.sh
files true true false ci/build-version.sh
files true true false LICENSE
files false true false android/app/build.gradle.kts
files false true false android/THIRD_PARTY.md
files false true false .github/workflows/android.yml
files false false false docs/ROADMAP.md README.md android/AGENTS.md android/RELEASE.md
files false false false .github/workflows/release.yml ci/release.py
files false true false docs/ROADMAP.md android/core/build.gradle.kts
files true true false contents/ui/main.qml android/app/build.gradle.kts
files true true false REUSE.toml
files true true false a-new-folder/file

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/ci" "$work/android" "$work/contents"
cp ci/changed-parts.sh "$work/ci/"
echo a > "$work/contents/a"
git -C "$work" init -q
save() {
    git -C "$work" add -A
    git -C "$work" -c user.name=Test -c user.email=test@example.org -c commit.gpgsign=false commit -q -m "$1"
}
save first
echo b > "$work/android/b ä"
save app
check "a commit for the app" false true false "$(sh "$work/ci/changed-parts.sh" HEAD~1)"
git -C "$work" mv contents/a android/a
save move
check "a file moved from the widget to the app" true true false "$(sh "$work/ci/changed-parts.sh" HEAD~1 HEAD)"
check "nothing changed" false false false "$(sh "$work/ci/changed-parts.sh" HEAD)"
check "no commit given" true true true "$(sh "$work/ci/changed-parts.sh" 2>/dev/null)"
check "a commit that is not there" true true true \
    "$(sh "$work/ci/changed-parts.sh" 0000000000000000000000000000000000000000 2>/dev/null)"
exit "$bad"
