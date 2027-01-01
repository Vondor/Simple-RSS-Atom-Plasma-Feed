#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Tests play-upload.py against a stand-in for Google on this computer.

Usage:  python3 android/tools/test-play-upload.py
Needs:  openssl.
"""

import base64
import http.server
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.parse

HERE = pathlib.Path(__file__).resolve().parent
EDITS = "/androidpublisher/v3/applications/de.serpentsoftware.simplerssfeed/edits"


class Google(http.server.BaseHTTPRequestHandler):
    """Does what the API's description says, as far as play-upload.py asks for it."""

    def log_message(self, *_):
        pass

    def answer(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def refuse(self, status, message):
        self.answer(status, {"error": {"code": status, "message": message}})

    def handle_all(self):
        play = self.server.play
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        path = self.path
        if path == "/token":
            play["asked"] = urllib.parse.parse_qs(body.decode())
            if play.get("bad_key"):
                return self.answer(400, {"error": "invalid_grant", "error_description": "Invalid JWT Signature."})
            return self.answer(200, {"access_token": "the-token"})
        if self.headers.get("Authorization") != "Bearer the-token":
            return self.refuse(401, "Who are you?")
        if play.get("no_app"):
            return self.refuse(404, "Package not found: de.serpentsoftware.simplerssfeed.")
        if path in play.get("lost", ()):
            return self.refuse(404, "Edit not found\nor expired.")
        if play.get("no_right"):
            return self.refuse(403, "The caller does not have permission")
        what = (self.command, path)
        if what == ("POST", EDITS):
            play["edit"] = {"bundles": list(play["bundles"])}
            return self.answer(200, {"id": "7"})
        if what == ("GET", f"{EDITS}/7/tracks"):
            return self.answer(200, {"tracks": [play["track"], {"track": "beta", "releases": [{"versionCodes": ["99999999"]}]}]} if "track" in play else {})
        if what == ("GET", f"{EDITS}/7/bundles"):
            known = play["edit"]["bundles"]
            return self.answer(200, {"bundles": [{"versionCode": one} for one in known]} if known else {})
        if what == ("POST", f"/upload{EDITS}/7/bundles?uploadType=media"):
            if int(body) in play["edit"]["bundles"]:
                return self.refuse(403, f"Version code {int(body)} has already been used.")
            play["edit"]["bundles"].append(int(body))
            play["uploads"] = play.get("uploads", 0) + 1
            return self.answer(200, {"versionCode": int(body)})
        if what == ("PUT", f"{EDITS}/7/tracks/internal"):
            play["edit"]["track"] = json.loads(body)
            return self.answer(200, {})
        if what == ("POST", f"{EDITS}/7:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"):
            one = play["edit"]["track"]["releases"][0]
            if play.get("draft_app") and one["status"] != "draft":
                return self.refuse(400, "Only releases with status draft may be created on draft app.")
            if play.get("in_review"):
                return self.refuse(400, "There are changes in review.")
            play["bundles"], play["track"] = play["edit"]["bundles"], play["edit"]["track"]
            play["commits"] = play.get("commits", 0) + 1
            return self.answer(200, {"id": "7"})
        return self.refuse(500, f"unexpected: {what}")

    do_GET = do_POST = do_PUT = handle_all


class PlayUploadTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.folder = tempfile.TemporaryDirectory()
        cls.key = pathlib.Path(cls.folder.name, "key.pem")
        subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", cls.key],
                       check=True, capture_output=True)
        cls.addClassCleanup(cls.folder.cleanup)

    def setUp(self):
        self.google = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Google)
        self.google.play = self.play = {"bundles": []}
        threading.Thread(target=self.google.serve_forever, daemon=True).start()
        self.addCleanup(self.google.server_close)
        self.addCleanup(self.google.shutdown)
        self.url = f"http://127.0.0.1:{self.google.server_port}"
        self.account = {"token_uri": f"{self.url}/token", "client_email": "robot@example.org",
                        "private_key": self.key.read_text(encoding="utf-8")}
        # The stand-in reads the version code out of the "bundle".
        self.bundle = pathlib.Path(self.folder.name, "app.aab")
        self.bundle.write_text("26123005", encoding="utf-8")

    def call(self, account=None, code="26123005"):
        env = {"PATH": os.environ["PATH"], "PLAY_API": self.url, "no_proxy": "*",
               "PLAY_SERVICE_ACCOUNT_JSON": json.dumps(self.account) if account is None else account}
        done = subprocess.run([sys.executable, HERE / "play-upload.py", self.bundle, "0.261230.5", code],
                              env=env, capture_output=True, text=True, check=False)
        self.assertNotIn("Traceback", done.stderr)
        self.assertNotIn("PRIVATE KEY", done.stdout + done.stderr)
        return done

    def works(self):
        done = self.call()
        self.assertEqual(0, done.returncode, done.stderr)
        return done.stdout

    def stops(self, words, **more):
        done = self.call(**more)
        self.assertEqual(1, done.returncode)
        self.assertIn(words, done.stderr)
        self.assertNotIn("track", self.play)

    def released(self):
        return self.play["track"]["releases"]

    def test_a_beta_goes_to_the_internal_test_only(self):
        self.assertIn("0.261230.5 is in Google Play's internal test", self.works())
        self.assertEqual([26123005], self.play["bundles"])
        self.assertEqual("internal", self.play["track"]["track"])
        self.assertEqual([{"name": "0.261230.5", "versionCodes": ["26123005"], "status": "completed"}], self.released())

    def test_the_sign_in_is_signed_with_the_accounts_key(self):
        self.works()
        head, claims, signature = self.play["asked"]["assertion"][0].split(".")
        plain = lambda text: base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))
        self.assertEqual("RS256", json.loads(plain(head))["alg"])
        self.assertEqual("robot@example.org", json.loads(plain(claims))["iss"])
        said = json.loads(plain(claims))
        self.assertEqual("https://www.googleapis.com/auth/androidpublisher", said["scope"])
        self.assertEqual(f"{self.url}/token", said["aud"])
        self.assertTrue(0 <= time.time() - said["iat"] < 60 and 0 < said["exp"] - said["iat"] <= 3600)
        self.assertEqual(["urn:ietf:params:oauth:grant-type:jwt-bearer"], self.play["asked"]["grant_type"])
        public, file = pathlib.Path(self.folder.name, "public.pem"), pathlib.Path(self.folder.name, "signature")
        subprocess.run(["openssl", "pkey", "-in", self.key, "-pubout", "-out", public], check=True)
        file.write_bytes(plain(signature))
        subprocess.run(["openssl", "dgst", "-sha256", "-verify", public, "-signature", file],
                       input=f"{head}.{claims}".encode(), check=True, capture_output=True)

    def test_it_can_be_repeated(self):
        self.works()
        self.works()
        self.assertEqual(1, self.play["uploads"])
        self.assertEqual(1, self.play["commits"])

    def test_a_draft_released_by_hand_stays_released(self):
        self.play["draft_app"] = True
        self.works()
        self.released()[0]["status"] = "completed"
        self.works()
        self.assertEqual("completed", self.released()[0]["status"])

    def test_another_refusal_makes_no_draft(self):
        self.play["in_review"] = True
        self.stops("changes in review")

    def test_a_version_uploaded_by_hand_is_not_uploaded_again(self):
        self.play["bundles"] = [26123005]
        self.works()
        self.assertNotIn("uploads", self.play)
        self.assertEqual("completed", self.released()[0]["status"])

    def test_an_app_that_is_not_set_up_gets_a_draft(self):
        self.play["draft_app"] = True
        self.assertRegex(self.works(), "^::warning::.*as a draft")
        self.assertEqual("draft", self.released()[0]["status"])

    def test_before_the_first_upload_by_hand_it_says_so_and_goes_on(self):
        self.play["no_app"] = True
        self.assertIn("The first version goes in by hand", self.works())

    def test_a_missing_right_stops_it(self):
        self.play["no_right"] = True
        self.stops("may not release this app")

    def test_only_an_unknown_app_counts_as_the_first_time(self):
        for path in ("/tracks", "/bundles", ":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"):
            self.play["lost"] = [f"{EDITS}/7{path}"]
            self.stops("404: Edit not found or expired.")

    def test_a_newer_version_stays(self):
        newer = {"track": "internal", "releases": [{"versionCodes": ["1"]}, {"versionCodes": ["26123101"], "status": "completed"}]}
        self.play.update(bundles=[26123005, 26123101], track=newer)
        done = self.call()
        self.assertEqual(1, done.returncode)
        self.assertIn("already has a newer version", done.stderr)
        self.assertEqual(newer, self.play["track"])

    def test_a_wrong_key_stops_it(self):
        self.stops("not the key file", account="{}")
        self.stops("not the key file", account="hello")
        self.stops("is damaged", account=json.dumps({**self.account, "private_key": "x"}))
        self.play["bad_key"] = True
        self.stops("Invalid JWT Signature.")

    def test_another_version_code_is_not_released(self):
        self.stops("not 26123006", code="26123006")

    def test_no_answer_is_explained(self):
        self.url = "http://127.0.0.1:9"
        self.stops("Google did not answer")


if __name__ == "__main__":
    unittest.main()
