#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Prints the version number that the next merge into main will get if it
# happens now, today in UTC. The release pull request puts it into
# version.properties. Another merge before it, or midnight UTC, makes the
# number wrong; the release workflow then stops, and this script is run again.
#
# It asks tools/build-version.sh about a commit made for this question only,
# which no branch holds, so both follow the same rule.
#
# Usage:  sh android/tools/next-version.sh [--write] [commit]
#           (nothing)  prints both lines, as in version.properties
#           --write    also puts them into version.properties
#           commit     the state of main to count from (default: fetches origin's main)
# Needs:  git with full history.

set -eu
cd "$(dirname "$0")/.."
write=false
base=""
for argument; do
    case "${argument}" in
        --write) write=true ;;
        -*) echo "next-version.sh: unknown option ${argument}" >&2; exit 1 ;;
        *) [ -z "${base}" ] || { echo "next-version.sh: only one commit, please" >&2; exit 1; }
           base=${argument} ;;
    esac
done
if [ -z "${base}" ]; then
    git fetch -q --no-tags origin main
    base=FETCH_HEAD
fi

base=$(git rev-parse --verify "${base}^{commit}")
next=$(GIT_AUTHOR_NAME=next GIT_AUTHOR_EMAIL=next@example.org GIT_COMMITTER_NAME=next GIT_COMMITTER_EMAIL=next@example.org \
    git commit-tree "${base}^{tree}" -p "${base}" -m "next version")
numbers=$(sh tools/build-version.sh --properties "${next}")
echo "${numbers}"

if "${write}"; then
    comments=$(grep '^#' version.properties || true)
    printf '%s\n%s\n' "${comments}" "${numbers}" > version.properties
fi
