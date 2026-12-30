#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Signs the app with the owner's key, and with no other: the key has to match
# the fingerprint in release-key.sha256. GitHub signs APK and bundle this way
# (.github/workflows/release.yml, RELEASE.md).
#
# Usage:  sh android/tools/sign-release.sh <unsigned file> <signed file>
#           Both files end in .apk, or both in .aab.
# Needs:  SIGNING_KEYSTORE (path of the key file), SIGNING_STORE_PASSWORD,
#         SIGNING_KEY_ALIAS and SIGNING_KEY_PASSWORD in the environment;
#         a Java JDK, python3; for an APK also ANDROID_HOME with build-tools 36.0.0.

set -eu
umask 077
prefix="sign-release.sh: "
if [ "${GITHUB_ACTIONS:-}" = true ]; then prefix="::error::"; fi
fail() { echo "${prefix}$1" >&2; exit 1; }
home=$(realpath "$(dirname "$0")/..")

want=$(grep -Ex '[0-9a-f]{64}' "${home}/release-key.sha256" || true)
[ "$(echo "${want}" | wc -w)" -eq 1 ] ||
    fail "Nothing was signed: android/release-key.sha256 does not hold exactly one fingerprint. See 'If it stops' in android/RELEASE.md."
[ $# -eq 2 ] || fail "Usage: sh android/tools/sign-release.sh <unsigned file> <signed file>"
for name in SIGNING_KEYSTORE SIGNING_STORE_PASSWORD SIGNING_KEY_ALIAS SIGNING_KEY_PASSWORD; do
    printenv "${name}" | grep -q . || fail "Nothing was signed: ${name} is empty. See 'Once: the key' in android/RELEASE.md."
done
alias=${SIGNING_KEY_ALIAS}
case "$1 $2" in
    *.apk\ *.apk) kind=apk ;;
    *.aab\ *.aab) kind=bundle ;;
    *) fail "Both files must end in .apk, or both in .aab." ;;
esac
[ -s "${SIGNING_KEYSTORE}" ] || fail "There is no key file ${SIGNING_KEYSTORE}."
[ -s "$1" ] || fail "There is no file $1."
[ "$(realpath "$1")" != "$(realpath -m "$2")" ] || fail "The signed file needs another name than the unsigned one."
for tool in keytool jarsigner; do
    command -v "${tool}" > /dev/null || fail "${tool} is missing. It is part of a Java JDK."
done

work=$(mktemp -d)
trap 'rm -rf "${work}"' EXIT
trap 'exit 1' HUP INT TERM

# First of all: does the password open the key, and is it the right key?
if ! keytool -exportcert -keystore "${SIGNING_KEYSTORE}" -storepass:env SIGNING_STORE_PASSWORD -alias "${alias}" -file "${work}/key.cer" > "${work}/keytool.txt" 2>&1; then
    cat "${work}/keytool.txt" >&2
    fail "Nothing was signed: SIGNING_STORE_PASSWORD does not open the key file, or the file is damaged or holds no key named ${alias} (SIGNING_KEY_ALIAS). Store them again, see 'Once: the key' in android/RELEASE.md."
fi
got=$(sha256sum < "${work}/key.cer" | cut -c 1-64)
[ "${got}" = "${want}" ] ||
    fail "Nothing was signed: this is another key. Its fingerprint is ${got}, but android/release-key.sha256 says ${want}. Use the one made for this app, see 'Once: the key' in android/RELEASE.md."

if [ "${kind}" = apk ]; then
    tools="${ANDROID_HOME:-}/build-tools/36.0.0"
    [ -x "${tools}/apksigner" ] || fail "ANDROID_HOME does not point to an Android SDK with build-tools 36.0.0."
    "${tools}/apksigner" sign --ks "${SIGNING_KEYSTORE}" --ks-key-alias "${alias}" \
        --ks-pass env:SIGNING_STORE_PASSWORD --key-pass env:SIGNING_KEY_PASSWORD \
        --v4-signing-enabled false --out "$2" "$1" > "${work}/apksigner.txt" 2>&1 ||
        { cat "${work}/apksigner.txt" >&2; rm -f "$2"; fail "The APK could not be signed: SIGNING_KEY_PASSWORD may be wrong, or the file $1 damaged."; }
    "${tools}/apksigner" verify --print-certs "$2" > "${work}/apk.txt"
    cat "${work}/apk.txt"
    grep -q "SHA-256 digest: ${want}\$" "${work}/apk.txt" || fail "The APK does not carry the key's signature."
    "${tools}/zipalign" -c -P 16 4 "$2"
    sh "${home}/tools/check-apk.sh" release "$2"
else
    jarsigner -keystore "${SIGNING_KEYSTORE}" -storepass:env SIGNING_STORE_PASSWORD \
        -keypass:env SIGNING_KEY_PASSWORD -signedjar "$2" "$1" "${alias}" > "${work}/jarsigner.txt" 2>&1 ||
        { cat "${work}/jarsigner.txt" >&2; rm -f "$2"; fail "The bundle could not be signed: SIGNING_KEY_PASSWORD may be wrong, or the file $1 damaged."; }
    # jarsigner ends well for an unsigned file too, so its words count, in English.
    jarsigner -J-Duser.language=en -verify "$2" > "${work}/bundle.txt"
    grep -q '^jar verified' "${work}/bundle.txt" || fail "The bundle is not signed."
    sh "${home}/tools/check-apk.sh" bundle "$2"
fi
echo "[ok] signed with the owner's key: $2"
