#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Signs the app with the owner's release key, and with no other: the key has to
# match the fingerprint in release-key.sha256. GitHub signs the APK this way
# (.github/workflows/android-release.yml), the owner the bundle for Google Play
# on the own computer (RELEASE.md).
#
# Usage:  sh android/tools/sign-release.sh <key folder> <unsigned file> <signed file>
#           Both files end in .apk, or both in .aab.
#           The key folder holds release.jks and password.txt.
#         sh android/tools/sign-release.sh --check
#           Only looks whether release-key.sha256 has a fingerprint.
# Needs:  a Java JDK, python3; for an APK also ANDROID_HOME with build-tools 36.0.0.

set -eu
umask 077
prefix="sign-release.sh: "
if [ "${GITHUB_ACTIONS:-}" = true ]; then prefix="::error::"; fi
fail() { echo "${prefix}$1" >&2; exit 1; }
home=$(realpath "$(dirname "$0")/..")
alias=rssfeed-release

want=$(grep -Ex '[0-9a-f]{64}' "${home}/release-key.sha256" || true)
[ "$(echo "${want}" | wc -w)" -eq 1 ] ||
    fail "Nothing was signed: android/release-key.sha256 does not hold exactly one fingerprint of the release key. Add it as android/RELEASE.md says under 'Put its fingerprint into the repository', then make a new release pull request."
if [ "${1:-}" = --check ]; then exit 0; fi

[ $# -eq 3 ] || fail "Usage: sh android/tools/sign-release.sh <key folder> <unsigned file> <signed file>"
case "$2 $3" in
    *.apk\ *.apk) kind=apk ;;
    *.aab\ *.aab) kind=bundle ;;
    *) fail "Both files must end in .apk, or both in .aab." ;;
esac
[ -s "$1/release.jks" ] && [ -s "$1/password.txt" ] || fail "The folder $1 does not hold release.jks and password.txt."
[ -s "$2" ] || fail "There is no file $2."
[ "$(realpath "$2")" != "$(realpath -m "$3")" ] || fail "The signed file needs another name than the unsigned one."
for tool in keytool jarsigner; do
    command -v "${tool}" > /dev/null || fail "${tool} is missing. It is part of a Java JDK."
done

work=$(mktemp -d)
trap 'rm -rf "${work}"' EXIT
trap 'exit 1' HUP INT TERM

# First of all: does the password open the key, and is it the right key?
if ! keytool -exportcert -keystore "$1/release.jks" -storepass:file "$1/password.txt" -alias "${alias}" -file "${work}/key.cer" > "${work}/keytool.txt" 2>&1; then
    cat "${work}/keytool.txt" >&2
    fail "Nothing was signed: the password does not open the release key, or the file is damaged or holds no key named ${alias}. Store both again from your folder, see 'Store the key' in android/RELEASE.md."
fi
got=$(sha256sum < "${work}/key.cer" | cut -c 1-64)
[ "${got}" = "${want}" ] ||
    fail "Nothing was signed: this is another key. Its fingerprint is ${got}, but android/release-key.sha256 says ${want}. Use the key folder from your backup, see 'Store the key' in android/RELEASE.md."

if [ "${kind}" = apk ]; then
    tools="${ANDROID_HOME:-}/build-tools/36.0.0"
    [ -x "${tools}/apksigner" ] || fail "ANDROID_HOME does not point to an Android SDK with build-tools 36.0.0."
    "${tools}/apksigner" sign --ks "$1/release.jks" --ks-key-alias "${alias}" --ks-pass "file:$1/password.txt" \
        --v4-signing-enabled false --out "$3" "$2" > "${work}/apksigner.txt" 2>&1 ||
        { cat "${work}/apksigner.txt" >&2; rm -f "$3"; fail "The APK could not be signed. The file $2 may be damaged."; }
    "${tools}/apksigner" verify --print-certs "$3" > "${work}/apk.txt"
    cat "${work}/apk.txt"
    grep -q "SHA-256 digest: ${want}\$" "${work}/apk.txt" || fail "The APK does not carry the release key's signature."
    "${tools}/zipalign" -c -P 16 4 "$3"
    sh "${home}/tools/check-apk.sh" release "$3"
else
    jarsigner -keystore "$1/release.jks" -storepass:file "$1/password.txt" -signedjar "$3" "$2" "${alias}" > "${work}/jarsigner.txt" 2>&1 ||
        { cat "${work}/jarsigner.txt" >&2; fail "The bundle could not be signed."; }
    # jarsigner ends well for an unsigned file too, so its words count, in English.
    jarsigner -J-Duser.language=en -verify "$3" > "${work}/bundle.txt"
    grep -q '^jar verified' "${work}/bundle.txt" || fail "The bundle is not signed."
    sh "${home}/tools/check-apk.sh" bundle "$3"
fi
echo "[ok] signed with the release key: $3"
