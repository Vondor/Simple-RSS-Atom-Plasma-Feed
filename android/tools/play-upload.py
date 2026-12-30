#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Puts a signed bundle into Google Play's internal test, and into nothing else.

Usage:  python3 android/tools/play-upload.py <signed .aab> <version> <version code>
Needs:  openssl; in PLAY_SERVICE_ACCOUNT_JSON the key file of a Google service
        account that may release this app to testing tracks (android/RELEASE.md).

Uses Google's own interface (Android Publisher API v3) without any library.
Can be repeated: a version that Google already has is not uploaded again.
"""

import base64
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

API = os.environ.get("PLAY_API", "https://androidpublisher.googleapis.com")
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
TRACK = "internal"
HELP = "See 'Google Play' in android/RELEASE.md."


class Stop(Exception):
    """The upload cannot go on; the text says why and what to do."""


class NoApp(Exception):
    """Google Play does not know the app yet."""


class Refused(Exception):
    """Google's answer to a request it did not accept."""

    def __init__(self, status, text):
        super().__init__(f"{status}: {text}")
        self.status, self.text = status, text


def ask(method, url, token=None, body=None, kind="application/json"):
    request = urllib.request.Request(url, data=body, method=method, headers={"Content-Type": kind})
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(request, timeout=300) as answer:
            try:
                return json.loads(answer.read() or b"{}")
            except ValueError:
                raise Stop("Google gave an answer that is not understood. Try again later.") from None
    except urllib.error.HTTPError as error:
        text = error.read().decode(errors="replace")
        try:
            found = json.loads(text)
            # The sign-in and the app interface word their errors differently.
            text = found.get("error_description") or found["error"]["message"]
        except (ValueError, KeyError, TypeError, AttributeError):
            pass
        raise Refused(error.code, " ".join(text.split())) from None
    except OSError as error:
        raise Stop(f"Google did not answer: {error}. Try again later.") from None


def coded(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=")


def sign_in():
    """Trades the service account's key for a token that lasts an hour at most."""
    try:
        account = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
        address, key, mail = account["token_uri"], account["private_key"], account["client_email"]
    except (ValueError, KeyError, TypeError):
        raise Stop(f"PLAY_SERVICE_ACCOUNT_JSON is not the key file of a Google service account. {HELP}") from None
    now = int(time.time())
    claims = {"iss": mail, "scope": SCOPE, "aud": address, "iat": now, "exp": now + 1800}
    text = b".".join(coded(json.dumps(part).encode()) for part in ({"alg": "RS256", "typ": "JWT"}, claims))
    # openssl reads the key only from a file: one that nobody else can open, gone right after.
    with tempfile.TemporaryDirectory() as folder:
        file = pathlib.Path(folder, "key.pem")
        file.touch(mode=0o600)
        file.write_text(key, encoding="utf-8")
        done = subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(file)], input=text, capture_output=True, check=False)
    if done.returncode:
        raise Stop(f"The key in PLAY_SERVICE_ACCOUNT_JSON is damaged. Store the file again. {HELP}")
    body = urllib.parse.urlencode({
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
        "assertion": (text + b"." + coded(done.stdout)).decode(),
    }).encode()
    try:
        return ask("POST", address, body=body, kind="application/x-www-form-urlencoded")["access_token"]
    except Refused as error:
        raise Stop(f"Google does not accept the service account's key ({error}). {HELP}") from None


def release(package, token, bundle, version, code, status):
    """One edit: everything in it counts only once it is committed."""
    edits = f"androidpublisher/v3/applications/{package}/edits"
    try:
        edit = ask("POST", f"{API}/{edits}", token, b"{}")["id"]
    except Refused as error:
        # Only here: later a 404 means something else, such as an edit that has expired.
        if error.status == 404:
            raise NoApp from None
        raise
    # A stopped run can be started again when a newer version is out already.
    for track in ask("GET", f"{API}/{edits}/{edit}/tracks", token).get("tracks", []):
        codes = [int(one) for each in track.get("releases", []) for one in each.get("versionCodes", [])]
        if track["track"] == TRACK and max(codes, default=0) > code:
            raise Stop(f"Google Play already has a newer version than {version}. Nothing was changed. Start a new beta instead.")
        if track["track"] == TRACK and code in codes:
            return
    known = ask("GET", f"{API}/{edits}/{edit}/bundles", token).get("bundles", [])
    if not any(one["versionCode"] == code for one in known):
        path = f"{API}/upload/{edits}/{edit}/bundles?uploadType=media"
        given = ask("POST", path, token, bundle.read_bytes(), "application/octet-stream")["versionCode"]
        if given != code:
            raise Stop(f"The bundle has the version code {given}, not {code}. Nothing was released.")
    track = {"track": TRACK, "releases": [{"name": version, "versionCodes": [str(code)], "status": status}]}
    ask("PUT", f"{API}/{edits}/{edit}/tracks/{TRACK}", token, json.dumps(track).encode())
    # Without the last part Google would cancel a review that is under way for the app.
    ask("POST", f"{API}/{edits}/{edit}:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW", token, b"")


def upload(package, bundle, version, code):
    token = sign_in()
    try:
        try:
            release(package, token, bundle, version, code, "completed")
        except Refused as error:
            # Google's words for an app whose set-up in the Play Console is not finished.
            if "draft app" not in error.text:
                raise
            release(package, token, bundle, version, code, "draft")
            say(f"::warning::{version} is in Google Play's internal test as a draft, because the app's set-up in the "
                "Play Console is not finished. Open Internal testing there and release it with one click.")
            return
    except NoApp:
        say(f"::warning::Google Play has no app {package} yet, so nothing was uploaded. The first version goes in "
            f"by hand. {HELP}")
        return
    except Refused as error:
        hint = f" Perhaps the service account may not release this app. {HELP}" if error.status in (401, 403) else ""
        raise Stop(f"Google Play refused {version} ({error}).{hint}") from None
    say(f"{version} is in Google Play's internal test. Phones get it as an update, sometimes only after a while.")


def say(line):
    print(line)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as file:
            file.write(f"{line.split('::')[-1]}\n\n")


def main():
    if len(sys.argv) != 4 or not sys.argv[3].isdigit():
        raise Stop(f"Usage: {__doc__.split('Usage:')[1].splitlines()[0].strip()}")
    bundle = pathlib.Path(sys.argv[1])
    brand = (pathlib.Path(__file__).parent.parent / "brand.properties").read_text(encoding="utf-8")
    package = next(line.split("=", 1)[1] for line in brand.splitlines() if line.startswith("applicationId="))
    upload(package, bundle, sys.argv[2], int(sys.argv[3]))


if __name__ == "__main__":
    try:
        main()
    except Stop as stop:
        prefix = "::error::" if os.environ.get("GITHUB_ACTIONS") else ""
        sys.exit(f"{prefix}{stop}")
