#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Checks that a built APK carries the name and id from brand.properties and the
# number from tools/build-version.sh, that no library asks Google Play services
# for an emoji font, and that Google's encrypted dependency list is not in it.
# Of a bundle only the last is checked: aapt2 cannot read it, and the same build makes both.
#
# Usage:  sh android/tools/check-apk.sh debug|release <file.apk>
#         sh android/tools/check-apk.sh bundle <file.aab>
# Needs:  ANDROID_HOME with build-tools 36.0.0, python3.

set -eu
apk=$(realpath "$2")
cd "$(dirname "$0")/.."
if [ "$1" = bundle ]; then
    exec python3 tools/dependency-block.py "${apk}"
fi
name=$(sed -n 's/^name=//p' brand.properties)
id=$(sed -n 's/^applicationId=//p' brand.properties)
if [ "$1" = debug ]; then
    name="${name} (Test)"
    id=$(sed -n 's/^testApplicationId=//p' brand.properties)
fi

info=$("${ANDROID_HOME}/build-tools/36.0.0/aapt2" dump badging "${apk}")
status=0
expect() {
    if echo "${info}" | grep -qF "$1"; then
        echo "[ok] $1"
    else
        echo "::error::$2 has no $1"
        status=1
    fi
}
expect "package: name='${id}' versionCode='$(sh tools/build-version.sh --code)' versionName='$(sh tools/build-version.sh)'" "${apk}"
expect "application-label:'${name}'" "${apk}"
expect "minSdkVersion:'28'" "${apk}"
expect "targetSdkVersion:'36'" "${apk}"

manifest=$("${ANDROID_HOME}/build-tools/36.0.0/aapt2" dump xmltree --file AndroidManifest.xml "${apk}")
if ! echo "${manifest}" | grep -qF androidx.startup.InitializationProvider; then
    echo "::error::${apk} does not start the background work: InitializationProvider is missing"
    status=1
elif echo "${manifest}" | grep -qF EmojiCompatInitializer; then
    echo "::error::${apk} asks Google Play services for an emoji font: remove EmojiCompatInitializer in the manifest"
    status=1
else
    echo "[ok] no request for an emoji font"
fi
python3 tools/dependency-block.py "${apk}" || status=1
exit "${status}"
