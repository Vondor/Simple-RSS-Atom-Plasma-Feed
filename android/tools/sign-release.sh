#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Signs the built release APK (for GitHub) and bundle (for Google Play) with the
# owner's release key, and checks the result. Used by
# .github/workflows/android-release.yml; RELEASE.md says how the key is made.
# The key lies in a private temporary folder only while this runs.
#
# Usage:  KEYSTORE=<key file as base64> PASSWORD=<its password> \
#             sh android/tools/sign-release.sh <folder for the signed files>
# Needs:  ANDROID_HOME with build-tools 36.0.0, Java, and a finished
#         sh tools/gradle.sh :app:assembleRelease :app:bundleRelease

set -eu
: "${KEYSTORE:?no key}" "${PASSWORD:?no password}"
mkdir -p "$1"
out=$(realpath "$1")
cd "$(dirname "$0")/.."
tools="${ANDROID_HOME}/build-tools/36.0.0"
alias=rssfeed-release

umask 077
work=$(mktemp -d)
trap 'rm -rf "${work}"' EXIT
trap 'exit 1' HUP INT TERM
printf '%s' "${KEYSTORE}" | base64 -d > "${work}/release.jks"
unset KEYSTORE

name="Simple-RSS-Feed-$(sh tools/build-version.sh)"
apk="${out}/${name}.apk"
bundle="${out}/${name}.aab"
"${tools}/apksigner" sign --ks "${work}/release.jks" --ks-key-alias "${alias}" --ks-pass env:PASSWORD \
    --out "${apk}" app/build/outputs/apk/release/app-release-unsigned.apk
rm -f "${apk}.idsig"
jarsigner -keystore "${work}/release.jks" -storepass:env PASSWORD -signedjar "${bundle}" \
    app/build/outputs/bundle/release/app-release.aab "${alias}" > "${work}/jarsigner.txt" ||
    { cat "${work}/jarsigner.txt" >&2; exit 1; }
rm -f "${work}/release.jks"

# The name in the key keeps another one, such as the test key, out of a release.
"${tools}/apksigner" verify --print-certs "${apk}" > "${work}/apk.txt"
cat "${work}/apk.txt"
grep -q 'CN=Simple RSS Feed$' "${work}/apk.txt" ||
    { echo "::error::the APK is not signed with the release key (android/RELEASE.md)"; exit 1; }
"${tools}/zipalign" -c -P 16 4 "${apk}"
# jarsigner ends well for an unsigned file too, so its words count.
jarsigner -verify "${bundle}" > "${work}/bundle.txt"
grep -q '^jar verified' "${work}/bundle.txt" || { echo "::error::the bundle is not signed"; exit 1; }
sh tools/check-apk.sh release "${apk}"
sh tools/check-apk.sh bundle "${bundle}"
ls -l "${out}"
