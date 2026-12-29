#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Prints the app's version number, 0.YYMMDD.N, worked out from the same git
# history and by the same rule as the widget's (ci/build-version.sh, D-025);
# only the first figure differs. Without git history (a source archive) it
# comes from version.properties. A shallow clone would count wrong, so it stops.
#
# Usage:  sh android/tools/build-version.sh [--code | --properties] [commit]
#           (nothing)     0.270118.3
#           --code        27011803, that is MAJOR * 100000000 + YYMMDD * 100 + N
#           --properties  both, as in version.properties
# Needs:  git, unless this is a source archive.

set -eu
MAJOR=0 # 1 once the owner declares the first stable version

cd "$(dirname "$0")/.."
show=name
case "${1:-}" in
    --code) show=code; shift ;;
    --properties) show=both; shift ;;
esac

fail() { echo "build-version.sh: $1" >&2; exit 1; }

# git must know this very folder, not a repository the archive was unpacked in.
if git ls-files --error-unmatch tools/build-version.sh >/dev/null 2>&1; then
    widget=$(sh ../ci/build-version.sh "${1:-HEAD}")
    name="${MAJOR}.${widget#*.}"
    file=""
else
    [ $# -eq 0 ] || fail "no git history, so no commit $1"
    name=$(sed -n 's/^versionName=//p' version.properties)
    file=$(sed -n 's/^versionCode=//p' version.properties)
fi

echo "${name}" | grep -Eq '^[0-9]+\.[0-9]{6}\.[0-9]+$' || fail "\"${name}\" is not MAJOR.YYMMDD.N"
major=${name%%.*}
n=${name##*.}
day=${name#*.}
day=${day%.*}
[ "${n}" -le 99 ] || fail "${name}: the version code has room for 100 builds a day only"
code=$((major * 100000000 + day * 100 + n))
if [ -n "${file}" ] && [ "${file}" != "${code}" ]; then
    fail "version.properties: versionCode ${file} does not belong to ${name}, expected ${code}"
fi

case "${show}" in
    name) echo "${name}" ;;
    code) echo "${code}" ;;
    both) echo "versionName=${name}"; echo "versionCode=${code}" ;;
esac
