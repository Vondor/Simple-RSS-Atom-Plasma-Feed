#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Checks ci/changed-parts.sh with lists of paths and with real commits.
#
# Usage:  sh ci/test-changed-parts.sh

set -eu
cd "$(dirname "$0")/.."
bad=0

check() { # <what> <expected widget> <expected app> <what the script said>
    if [ "$4" = "widget=$2
app=$3" ]; then
        echo "ok: $1"
    else
        echo "WRONG: $1: expected $2 $3, got: $4"
        bad=1
    fi
}
files() { # <expected widget> <expected app> <path>...
    widget=$1
    app=$2
    shift 2
    check "$*" "$widget" "$app" "$(printf '%s\n' "$@" | sh ci/changed-parts.sh --files)"
}

files true false contents/ui/main.qml
files true false translate/de.po metadata.json
files true false ci/lint.sh
files true false .github/workflows/ci.yml
files true true ci/changed-parts.sh
files true true ci/build-version.sh
files true true LICENSE
files false true android/app/build.gradle.kts
files false true android/THIRD_PARTY.md
files false true .github/workflows/android.yml
files false false docs/ROADMAP.md README.md android/AGENTS.md
files false true docs/ROADMAP.md android/core/build.gradle.kts
files true true contents/ui/main.qml android/app/build.gradle.kts
files true true REUSE.toml
files true true a-new-folder/file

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
check "a commit for the app" false true "$(sh "$work/ci/changed-parts.sh" HEAD~1)"
git -C "$work" mv contents/a android/a
save move
check "a file moved from the widget to the app" true true "$(sh "$work/ci/changed-parts.sh" HEAD~1 HEAD)"
check "nothing changed" false false "$(sh "$work/ci/changed-parts.sh" HEAD)"
check "no commit given" true true "$(sh "$work/ci/changed-parts.sh" 2>/dev/null)"
check "a commit that is not there" true true \
    "$(sh "$work/ci/changed-parts.sh" 0000000000000000000000000000000000000000 2>/dev/null)"
exit "$bad"
