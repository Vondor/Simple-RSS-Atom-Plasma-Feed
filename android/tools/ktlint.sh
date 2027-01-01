#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Checks the Kotlin code style with a pinned ktlint, compared by checksum.
# The settings are in .editorconfig.
#
# Usage:  sh android/tools/ktlint.sh            check
#         sh android/tools/ktlint.sh --format   fix what can be fixed
# Needs:  Java, curl, sha256sum. Downloads 72 MB once into build/.

set -eu
VERSION=1.8.0
SHA256=369ad2b789f95a011f807e1fcb690ccef80bd7cd014fd139e73ae82dcc0baeab

cd "$(dirname "$0")/.."
jar="build/ktlint-${VERSION}.jar"
if [ ! -f "${jar}" ]; then
    mkdir -p build
    curl -fsSL --retry 5 --retry-delay 20 -o "${jar}.part" \
        "https://repo1.maven.org/maven2/com/pinterest/ktlint/ktlint-cli/${VERSION}/ktlint-cli-${VERSION}-all.jar"
    mv "${jar}.part" "${jar}"
fi
if ! echo "${SHA256}  ${jar}" | sha256sum -c - >/dev/null; then
    rm -f "${jar}"
    echo "ktlint.sh: the download does not have the expected checksum, deleted it" >&2
    exit 1
fi
java -jar "${jar}" "$@" "**/*.kt" "**/*.kts" "!**/build/**"
