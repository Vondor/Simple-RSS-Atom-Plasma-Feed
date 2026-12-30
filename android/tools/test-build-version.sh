#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Tests tools/build-version.sh and tools/source-archive.sh in a throw-away copy:
# from the file, from git history, and the cases that have to stop.
#
# Usage:  sh android/tools/test-build-version.sh

set -eu
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "${work}"' EXIT
mkdir -p "${work}/ci" "${work}/android/tools"
cp ci/build-version.sh "${work}/ci/"
cp android/tools/build-version.sh android/tools/source-archive.sh "${work}/android/tools/"
cd "${work}"

status=0
expect() { # what, expected, command...
    what=$1; want=$2; shift 2
    got=$("$@" 2>/dev/null) || got=stopped
    if [ "${got}" = "${want}" ]; then echo "[ok] ${what}"; else echo "[failed] ${what}: ${got}, expected ${want}"; status=1; fi
}
file() { printf 'versionName=%s\nversionCode=%s\n' "$1" "$2" > android/version.properties; }
script=android/tools/build-version.sh

file 0.270118.3 27011803
expect "file: name" 0.270118.3 sh "${script}"
expect "file: code" 27011803 sh "${script}" --code
file 1.270118.0 127011800
expect "file: code after the first stable version" 127011800 sh "${script}" --code
file 0.270118.3 27011804
expect "file: name and code disagree" stopped sh "${script}"
file 0.270118.100 27011900
expect "more than 100 builds a day" stopped sh "${script}"

export GIT_CONFIG_GLOBAL=/dev/null GIT_AUTHOR_NAME=Test GIT_AUTHOR_EMAIL=test@example.org
export GIT_COMMITTER_NAME=Test GIT_COMMITTER_EMAIL=test@example.org
git init -q
expect "archive unpacked in another repository" stopped sh "${script}"
git add .
commit() { GIT_COMMITTER_DATE="$1" git commit -q --allow-empty -m test; }
commit "2027-01-17T12:00:00Z"
commit "2027-01-18T00:30:00Z"
commit "2027-01-19T01:00:00+0200"
expect "git: second build of the day, in UTC" 0.270118.1 sh "${script}"
expect "git: code" 27011801 sh "${script}" --code
expect "git: an earlier commit" 0.270117.0 sh "${script}" HEAD~2
expect "git: no such commit" stopped sh "${script}" nothing

# The archive lies outside, because git would find the repository around it.
unpacked=$(mktemp -d)
trap 'rm -rf "${work}" "${unpacked}"' EXIT
before=$(git status --porcelain)
sh android/tools/source-archive.sh "${unpacked}/feeds-source.tar.gz"
tar -xzf "${unpacked}/feeds-source.tar.gz" -C "${unpacked}"
expect "source of a release: number without git" 27011801 sh "${unpacked}/feeds-source/${script}" --code
expect "source of a release: the repository stays as it was" "${before}" git status --porcelain
git clone -q --depth 1 "file://${work}" shallow
expect "shallow clone" stopped sh "shallow/${script}"
exit "${status}"
