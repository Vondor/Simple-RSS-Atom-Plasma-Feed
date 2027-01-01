#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Runs the Gradle version named in gradle/wrapper/gradle-wrapper.properties,
# compared by checksum. It takes the place of the usual gradlew with its
# gradle-wrapper.jar, so that this repository holds no program file (the
# widget's Lint check expects text files only).
#
# Usage:  sh android/tools/gradle.sh <anything Gradle takes>   (runs in android/)
# Needs:  Java, curl, sha256sum, unzip. Downloads about 150 MB once into build/.

set -eu
cd "$(dirname "$0")/.."
props=gradle/wrapper/gradle-wrapper.properties
url=$(sed -n 's/^distributionUrl=//p' "${props}" | sed 's/\\//g')
sha=$(sed -n 's/^distributionSha256Sum=//p' "${props}")
zip="build/gradle-dist/${url##*/}"
dir="${zip%-bin.zip}"
if [ ! -x "${dir}/bin/gradle" ]; then
    mkdir -p build/gradle-dist
    curl -fsSL --retry 5 --retry-delay 20 -o "${zip}" "${url}"
    if ! echo "${sha}  ${zip}" | sha256sum -c - > /dev/null; then
        rm -f "${zip}"
        echo "gradle.sh: the download does not have the expected checksum, deleted it" >&2
        exit 1
    fi
    unzip -q -o "${zip}" -d build/gradle-dist
    rm -f "${zip}"
fi
exec "${dir}/bin/gradle" "$@"
