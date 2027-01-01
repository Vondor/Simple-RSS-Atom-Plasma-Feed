#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Tests ci/release.py in a throw-away repository, with a stand-in for gh.

Usage:  python3 ci/test-release.py
Needs:  git.
"""

import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import unittest

HERE = pathlib.Path(__file__).resolve().parent.parent
REPO = "someone/feeds"

# Keeps GitHub's releases in a file and does only what ci/release.py asks for.
GH = r'''
import json, os, subprocess, sys
state = json.load(open(os.environ["STATE"]))
releases, args = state["releases"], sys.argv[1:]
option = lambda name: args[args.index(name) + 1]
find = lambda tag: next(one for one in releases if one["tag_name"] == tag)
def latest(tag):
    for one in releases: one["latest"] = one["tag_name"] == tag
if args[0] == "api" and "/actions/workflows/" in args[1]:
    assert args[1].endswith("per_page=100"), "GitHub gives only 30 runs otherwise"
    print(json.dumps({"workflow_runs": state["runs"][args[1].split("/")[5]]}))
elif args[0] == "api" and args[1].endswith("/jobs?per_page=100"):
    file, commit = args[1].split("/")[5].split(":")
    job = {"ci.yml": "Package and translations", "android.yml": "Android: app, lint and dependencies"}[file]
    print(json.dumps({"jobs": [{"name": job, "conclusion": "skipped" if commit in state["left_out"] else "success"}]}))
elif args[0] == "api" and args[1].endswith("/releases/latest"):
    print(next(one["tag_name"] for one in releases if one.get("latest")))
elif args[0] == "api":
    pages = [releases[:1], releases[1:]]
    print(json.dumps(pages if "--slurp" in args and "--paginate" in args else releases[:1]))
elif args[1] == "create":
    if any(one["tag_name"] == args[2] for one in releases): sys.exit("already exists")
    files = [one for one in args[3:args.index("--target")]]
    assert all(os.path.exists(one) for one in files)
    subprocess.run(["git", "tag", "-f", args[2], option("--target")], check=True, capture_output=True)
    assert "--prerelease" in args and "--latest=false" in args
    releases.append({"tag_name": args[2], "name": option("--title"), "body": option("--notes"),
                     "draft": False, "prerelease": True, "files": [os.path.basename(one) for one in files]})
elif args[1] == "delete":
    assert "--cleanup-tag" not in args
    releases.remove(find(args[2]))
elif args[1] == "edit":
    one = find(args[2])
    if "--title" in args: one["name"] = option("--title")
    if "--notes" in args: one["body"] = option("--notes")
    if "--prerelease=false" in args: one["prerelease"] = False
    state["asked"] = [one for one in args if one.startswith("--latest")]
    if "--latest" in args or "--latest=true" in args: latest(args[2])
    # GitHub's own choice, should "--latest=false" ever stop being enough.
    elif os.environ.get("GITHUB_IGNORES_LATEST"): latest(args[2])
else:
    sys.exit("unknown: " + " ".join(args))
json.dump(state, open(os.environ["STATE"], "w"))
'''


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.root = pathlib.Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root)
        self.repo = self.root / "repo"
        for file in ("ci/release.py", "ci/build-version.sh", "android/tools/build-version.sh"):
            (self.repo / file).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(HERE / file, self.repo / file)
        tools = self.root / "bin"
        tools.mkdir()
        (tools / "gh").write_text(f"#!{sys.executable}\n{GH}", encoding="utf-8")
        (tools / "gh").chmod(0o755)
        self.state = self.root / "state.json"
        self.write({"releases": [], "runs": {"ci.yml": [], "android.yml": []}, "left_out": []})
        self.env = {
            "PATH": f"{tools}:{os.environ['PATH']}",
            "HOME": str(self.root),
            "STATE": str(self.state),
            "GH_REPO": REPO,
            "GIT_CONFIG_GLOBAL": "/dev/null",
            **{f"GIT_{who}_{what}": value for who in ("AUTHOR", "COMMITTER")
               for what, value in (("NAME", "Test"), ("EMAIL", "test@example.org"))},
        }
        (self.root / "file.zip").write_text("x", encoding="utf-8")
        self.merges = 0
        self.git("init", "-q", "-b", "main")
        self.merge("contents/a", "feat(widget): begin")
        self.merge("android/app/src/main/a", "feat(android): begin")

    # The stand-in's state

    def read(self):
        return json.loads(self.state.read_text(encoding="utf-8"))

    def write(self, state):
        self.state.write_text(json.dumps(state), encoding="utf-8")

    def releases(self):
        return {one["tag_name"]: one for one in self.read()["releases"]}

    def names(self):
        return sorted(one["name"] for one in self.read()["releases"])

    def latest(self):
        return [tag for tag, one in self.releases().items() if one.get("latest")]

    # The repository

    def git(self, *command):
        done = subprocess.run(["git", *command], cwd=self.repo, env=self.env, capture_output=True, text=True, check=True)
        return done.stdout.strip()

    def merge(self, path, title):
        """A merged pull request that changes one file, with green checks; gives its commit."""
        self.merges += 1
        self.env["GIT_COMMITTER_DATE"] = f"2027-01-18T{self.merges:02}:00:00Z"
        file = self.repo / path
        if self.merges > 1:
            self.git("switch", "-q", "-c", f"branch-{self.merges}")
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(str(self.merges), encoding="utf-8")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "a commit of the branch")
        if self.merges > 1:
            self.git("switch", "-q", "main")
            merge = f"Merge pull request #{self.merges} from someone/branch-{self.merges}"
            self.git("merge", "-q", "--no-ff", "-m", f"{merge}\n\n{title}", f"branch-{self.merges}")
        commit = self.git("rev-parse", "HEAD")
        self.checked(commit)
        return commit

    def checked(self, commit, status="completed", conclusion="success", event="push", files=("ci.yml", "android.yml")):
        state = self.read()
        for file in files:
            runs = state["runs"][file]
            runs[:] = [one for one in runs if one["head_sha"] != commit]
            runs.insert(0, {"id": f"{file}:{commit}", "head_sha": commit, "event": event, "status": status,
                            "conclusion": conclusion, "html_url": "the run"})
        self.write(state)

    def call(self, *command, **more):
        return subprocess.run([sys.executable, "ci/release.py", *command], cwd=self.repo,
                              env={**self.env, **more}, capture_output=True, text=True, check=False)

    def works(self, *command, **more):
        done = self.call(*command, **more)
        self.assertEqual(0, done.returncode, done.stderr)
        return done.stdout

    def stops(self, words, *command):
        before = self.state.read_text(encoding="utf-8")
        done = self.call(*command)
        self.assertEqual(1, done.returncode, done.stdout)
        self.assertIn(words, done.stderr)
        self.assertEqual(before, self.state.read_text(encoding="utf-8"))

    def beta(self, product, commit="HEAD"):
        commit = self.git("rev-parse", commit)
        self.works("check", product, commit)
        self.works("beta", product, commit, str(self.root / "file.zip"))

    # The tests

    def test_a_new_beta_replaces_the_one_before_and_inherits_its_changes(self):
        self.beta("widget")
        self.works("stable", "widget")
        self.merge("contents/a", "feat(widget): one")
        self.beta("widget")
        self.merge("contents/a", "fix(widget)!: two")
        self.beta("widget")
        self.assertEqual(["Plasma widget 1.270118.1 (stable)", "Plasma widget 1.270118.3 (beta)"], self.names())
        text = self.releases()["v1.270118.3"]["body"]
        self.assertIn("Changes since v1.270118.1:\n\n- Two (#4)\n- One (#3)\n", text)
        self.assertEqual("v1.270118.1\nv1.270118.2\nv1.270118.3", self.git("tag"), "the tags stay")

    def test_each_product_has_its_own_beta_and_its_own_changes(self):
        for product in ("widget", "app"):
            self.beta(product)
            self.works("stable", product)
        self.merge("contents/a", "feat(widget): for the desktop")
        self.beta("widget")
        self.merge("android/core/src/main/a", "feat(android): for the phone")
        self.beta("app")
        found = self.releases()
        self.assertEqual(4, len(found))
        self.assertIn("- For the desktop (#3)", found["v1.270118.2"]["body"])
        self.assertNotIn("phone (#", found["v1.270118.2"]["body"])
        self.assertIn("- For the phone (#4)", found["android-v1.270118.3"]["body"])
        self.assertNotIn("desktop", found["android-v1.270118.3"]["body"])

    def test_stable_keeps_tag_files_and_text(self):
        self.beta("widget")
        state = self.read()
        state["releases"][0]["body"] = state["releases"][0]["body"].replace("The first version.", "Typed by hand.")
        self.write(state)
        self.works("stable", "widget")
        one = self.releases()["v1.270118.1"]
        self.assertEqual("Plasma widget 1.270118.1 (stable)", one["name"])
        self.assertFalse(one["prerelease"])
        self.assertEqual(["file.zip"], one["files"])
        self.assertIn("Typed by hand.", one["body"])
        self.assertNotIn("This is a beta", one["body"])

    def test_the_latest_release_is_always_the_stable_widget(self):
        self.beta("widget")
        self.works("stable", "widget")
        self.beta("app")
        self.assertEqual(["v1.270118.1"], self.latest())
        self.works("stable", "app")
        self.assertEqual(["v1.270118.1"], self.latest())
        self.assertEqual(["--latest=false"], self.read()["asked"])

    def test_the_widget_gets_its_place_back(self):
        self.beta("widget")
        self.works("stable", "widget")
        self.beta("app")
        self.works("stable", "app", GITHUB_IGNORES_LATEST="1")
        self.assertEqual(["v1.270118.1"], self.latest())

    def test_the_app_links_to_the_widget_and_not_the_other_way_round(self):
        self.beta("widget")
        self.beta("app")
        found = self.releases()
        self.assertIn(f"https://github.com/{REPO}/releases/latest", found["android-v1.270118.1"]["body"])
        self.assertNotIn("Android", found["v1.270118.1"]["body"])

    def test_a_release_from_before_these_rules_counts_as_stable(self):
        self.git("tag", "v1.270118.0", "HEAD^1")
        state = self.read()
        state["releases"] = [{"tag_name": "v1.270118.0", "name": "v1.270118.0", "body": "", "draft": False,
                              "prerelease": False, "latest": True}]
        self.write(state)
        head = self.git("rev-parse", "HEAD")
        self.stops("Nothing has changed in the Plasma widget since v1.270118.0", "check", "widget", head)
        self.merge("contents/a", "feat(widget): one")
        self.beta("widget")
        self.assertIn("Changes since v1.270118.0:\n\n- One (#3)\n", self.releases()["v1.270118.2"]["body"])

    def test_stable_needs_a_beta_of_the_same_product(self):
        self.beta("widget")
        self.stops("There is no beta of the Android app", "stable", "app")
        self.works("stable", "widget")
        self.stops("There is no beta of the Plasma widget", "stable", "widget")

    def test_no_second_release_of_one_commit(self):
        self.beta("widget")
        self.stops("already published", "check", "widget", self.git("rev-parse", "HEAD"))
        self.stops("already published", "beta", "widget", self.git("rev-parse", "HEAD"), str(self.root / "file.zip"))

    def test_a_tag_of_another_commit_stops_it(self):
        self.git("tag", "v1.270118.1", "HEAD^1")
        head = self.git("rev-parse", "HEAD")
        self.stops("belongs to another commit", "check", "widget", head)
        self.stops("belongs to another commit", "beta", "widget", head, str(self.root / "file.zip"))

    def test_the_checks_of_main_must_be_green(self):
        head = self.git("rev-parse", "HEAD")
        self.checked(head, "in_progress", None)
        self.stops("still running", "check", "app", head)
        self.checked(head, conclusion="failure")
        self.stops("not green", "check", "app", head)
        state = self.read()
        state["runs"]["android.yml"].pop(0)
        self.write(state)
        self.stops("have not started", "check", "app", head)

    def test_a_later_change_of_something_else_needs_no_new_checks(self):
        self.merge("docs/a", "docs: a word")
        state = self.read()
        state["runs"]["android.yml"].pop(0)
        self.write(state)
        self.works("check", "app", self.git("rev-parse", "HEAD"))

    def test_a_run_that_left_the_product_out_does_not_hide_a_red_one(self):
        broken = self.merge("contents/a", "feat(widget): broken")
        self.checked(broken, conclusion="failure")
        head = self.merge("docs/a", "docs: a word")
        state = self.read()
        state["left_out"] = [head]
        self.write(state)
        self.stops("not green", "check", "widget", head)
        self.checked(broken)
        self.checked(head)
        self.works("check", "widget", head)

    def test_a_repair_outside_the_product_counts_after_a_run_by_hand(self):
        self.checked(self.merge("contents/a", "feat(widget): one"), conclusion="failure")
        head = self.merge("ci/a", "fix(ci): a repair")
        state = self.read()
        state["left_out"] = [head]
        self.write(state)
        self.stops("start the workflow ci.yml on main by hand", "check", "widget", head)
        state["left_out"] = []
        self.write(state)
        self.checked(head, event="workflow_dispatch")
        self.works("check", "widget", head)

    def test_only_the_own_checks_and_only_those_of_main_count(self):
        head = self.git("rev-parse", "HEAD")
        self.checked(head, conclusion="failure", files=["android.yml"])
        self.works("check", "widget", head)
        self.stops("not green", "check", "app", head)
        head = self.merge("contents/a", "feat(widget): one")
        self.checked(head, event="schedule")
        self.stops("have not started", "check", "widget", head)

    def test_a_red_weekly_run_counts_until_a_newer_one_is_green(self):
        head = self.git("rev-parse", "HEAD")
        state = self.read()
        state["runs"]["android.yml"].insert(0, {
            "id": f"android.yml:{head}", "head_sha": head, "event": "schedule", "status": "completed",
            "conclusion": "failure", "html_url": "the run"})
        self.write(state)
        self.stops("not green", "check", "app", head)
        self.works("check", "widget", head)
        self.checked(head, event="workflow_dispatch")
        self.works("check", "app", head)

    def test_files_that_go_out_with_the_app_count_as_a_change(self):
        for path in ("android/LICENSE-APP-STORE.md", "android/release-key.sha256", "android/tools/source-archive.sh"):
            self.assertTrue((HERE / path).is_file(), path)
            self.beta("app")
            head = self.merge("docs/a", "docs: a word")
            self.stops("Nothing has changed", "check", "app", head)
            self.merge(path, "fix(android): a word")
        self.beta("app")

    def test_all_parts_exist(self):
        source = (HERE / "ci/release.py").read_text(encoding="utf-8")
        scope = {"__name__": "release"}
        exec(compile(source, "ci/release.py", "exec"), scope)
        for product in scope["PRODUCTS"].values():
            for part in product["parts"]:
                self.assertTrue(list(HERE.glob(part)), part)

    def test_a_release_without_a_title_is_no_dead_end(self):
        self.beta("widget")
        state = self.read()
        state["releases"][0]["name"] = None
        self.write(state)
        self.works("stable", "widget")
        self.assertEqual(["v1.270118.1 (stable)"], self.names())

    def test_commits_that_main_does_not_hold_do_not_count(self):
        head = self.merge("contents/a", "feat(widget): one")
        self.git("switch", "-q", "-c", "aside", "HEAD^1")
        self.git("commit", "-q", "--allow-empty", "-m", "aside")
        aside = self.git("rev-parse", "HEAD")
        self.git("switch", "-q", "main")
        self.checked(aside, conclusion="failure")
        self.works("check", "widget", head)
        self.git("tag", "v1.260101.0", aside)
        state = self.read()
        state["releases"] = [{"tag_name": "v1.260101.0", "name": "aside", "body": "", "draft": False, "prerelease": False}]
        self.write(state)
        self.beta("widget")
        self.assertIn("The first version.", self.releases()["v1.270118.2"]["body"])

    def test_a_title_changed_by_hand_is_no_dead_end(self):
        self.beta("widget")
        state = self.read()
        state["releases"][0]["name"] = "For trying out"
        self.write(state)
        self.works("stable", "widget")
        self.assertEqual(["For trying out (stable)"], self.names())

    def test_the_job_names_are_the_real_ones(self):
        for file, job in (("ci.yml", "Package and translations"), ("android.yml", "Android: app, lint and dependencies")):
            text = (HERE / ".github/workflows" / file).read_text(encoding="utf-8")
            self.assertRegex(text, rf'(?m)^    name: "?{job}"?$')
            self.assertIn("  workflow_dispatch:", text)

    def test_an_older_commit_never_replaces_a_newer_release(self):
        older = self.git("rev-parse", "HEAD")
        self.merge("contents/a", "feat(widget): one")
        self.beta("widget")
        self.stops("is not newer", "beta", "widget", older, str(self.root / "file.zip"))
        self.works("stable", "widget")
        self.stops("is not newer", "beta", "widget", older, str(self.root / "file.zip"))

    def test_a_beta_left_behind_never_becomes_stable(self):
        self.beta("widget")
        left = self.read()["releases"][0]
        self.merge("translate/de.po", "fix(widget): a word")
        self.beta("widget")
        state = self.read()
        state["releases"].insert(0, left)
        self.write(state)
        self.works("stable", "widget")
        self.assertEqual(["Plasma widget 1.270118.2 (stable)"], self.names())
        state = self.read()
        state["releases"].append(left)
        self.write(state)
        self.stops("There is no beta", "stable", "widget")

    def test_no_second_beta_without_a_change(self):
        self.beta("widget")
        head = self.merge("docs/a", "docs: a word")
        self.stops("since v1.270118.1", "check", "widget", head)

    def test_the_tenth_build_of_a_day_is_newer_than_the_ninth(self):
        for _ in range(8):
            self.merge("contents/a", "feat(widget): more")
        self.beta("widget")
        self.works("stable", "widget")
        self.merge("contents/a", "feat(widget): the tenth")
        self.beta("widget")
        self.assertIn("Changes since v1.270118.9:\n\n- The tenth", self.releases()["v1.270118.10"]["body"])
        self.works("stable", "widget")
        self.beta("app")
        self.works("stable", "app", GITHUB_IGNORES_LATEST="1")
        self.assertEqual(["v1.270118.10"], self.latest())

    def test_a_draft_is_no_beta(self):
        self.beta("widget")
        state = self.read()
        state["releases"][0]["draft"] = True
        self.write(state)
        self.stops("There is no beta", "stable", "widget")

    def test_a_wrong_call_is_explained(self):
        self.stops("Usage:", "stable", "both")


if __name__ == "__main__":
    unittest.main()
