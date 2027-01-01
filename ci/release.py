#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""The rules of a release, for .github/workflows/release.yml (D-033).

The repository has two products with releases of their own, told apart by their
tags. Each has at most one beta. A new beta replaces the one before and lists
every change since the product's last stable release. "Stable" builds nothing:
it turns the beta into the stable release, with the same files. The newest
stable widget is always GitHub's "latest release".

Usage:  python3 ci/release.py check  <widget|app> <commit>
            stops unless a beta of this commit makes sense and its checks passed
        python3 ci/release.py beta   <widget|app> <commit> <file>...
        python3 ci/release.py stable <widget|app>
Needs:  git with full history and all tags, gh with GH_TOKEN and GH_REPO.
"""

import json
import os
import re
import subprocess
import sys

BETA = " (beta)"
STABLE = " (stable)"
# "Stable" removes this line; everything else in the text stays.
BETA_NOTE = "**This is a beta: a version to try out.**"
PRODUCTS = {
    "widget": {
        "name": "Plasma widget",
        "tag": r"v[0-9]+\.[0-9]{6}\.[0-9]+",
        "prefix": "v",
        "checks": ("ci.yml", "Package and translations"),
        "version": ["sh", "ci/build-version.sh"],
        "parts": ["contents", "translate/*.po", "metadata.json", "LICENSE", "ci/build-plasmoid.sh", "ci/build-release.sh"],
        "about": "The widget for KDE Plasma 6. The file ending in .plasmoid installs it, "
        "the one ending in .tar.gz is its source. It is also in the "
        "[KDE Store](https://store.kde.org/p/2363221), which gets stable versions only.\n\n"
        "**After an update, log out and back in.** Until then Plasma keeps running the old version: "
        "new settings are not kept and new texts stay in English.",
    },
    "app": {
        "name": "Android app",
        "tag": r"android-v[0-9]+\.[0-9]{6}\.[0-9]+",
        "prefix": "android-v",
        "checks": ("android.yml", "Android: app, lint and dependencies"),
        "version": ["sh", "android/tools/build-version.sh"],
        "parts": [
            "android/app/src/main",
            "android/app/build.gradle.kts",
            "android/core/src/main",
            "android/core/build.gradle.kts",
            "android/brand.properties",
            "android/gradle",
            "android/gradle.properties",
            "android/build.gradle.kts",
            "android/settings.gradle.kts",
            "android/tools/build-version.sh",
            "android/tools/sign-release.sh",
            "android/tools/source-archive.sh",
            "android/release-key.sha256",
            "android/LICENSE-APP-STORE.md",
            "LICENSE",
        ],
        "about": "The app for Android 9 and newer. Open the file ending in .apk on the phone to install or "
        "update it; the one ending in .tar.gz is its source. Looking for the widget for KDE Plasma? "
        "Its newest version is [here](https://github.com/{repo}/releases/latest).\n\n"
        "**If the widget does not refresh while the phone is locked,** the phone saves battery: "
        "allow the app to use the battery without restrictions in the phone's settings.",
    },
}


class Stop(Exception):
    """The release cannot go on; the text says why and what to do."""


def run(*command):
    done = subprocess.run(command, capture_output=True, text=True, check=False)
    if done.returncode:
        raise Stop(f"{' '.join(command[:3])} failed: {done.stderr.strip()}")
    return done.stdout.strip()


def succeeds(*command):
    return subprocess.run(command, capture_output=True, check=False).returncode == 0


def api(path):
    """All entries of a list that GitHub gives out in pages."""
    pages = json.loads(run("gh", "api", "--paginate", "--slurp", path))
    return [entry for page in pages for entry in page]


def commit_of(tag):
    """The commit of a tag, or None. Without it a missing tag would look like a changed one."""
    if not succeeds("git", "rev-parse", "-q", "--verify", f"refs/tags/{tag}^{{commit}}"):
        return None
    return run("git", "rev-parse", f"refs/tags/{tag}^{{commit}}")


def releases_of(product):
    """The public releases of one product, newest number first. Drafts do not count."""
    pattern = re.compile(PRODUCTS[product]["tag"])
    found = [
        release
        for release in api(f"repos/{os.environ['GH_REPO']}/releases?per_page=100")
        if not release["draft"] and pattern.fullmatch(release["tag_name"])
    ]
    return sorted(found, key=lambda one: number(one["tag_name"]), reverse=True)


def number(tag):
    return [int(part) for part in tag.rsplit("v", 1)[1].split(".")]


def betas(releases):
    return [one for one in releases if one["prerelease"]]


def last_stable(releases, commit):
    """The tag of the newest stable release that the commit already contains, or None."""
    for release in releases:
        tag = release["tag_name"]
        if not release["prerelease"] and commit_of(tag) and is_ancestor(commit_of(tag), commit):
            return tag
    return None


def is_ancestor(before, after):
    return succeeds("git", "merge-base", "--is-ancestor", before, after)


def changes(product, since, commit):
    """One line for each merge that changed what the product is made of, newest first."""
    # Each merge is compared with main before it. "git log -- <parts>" leaves merges out in some histories.
    merges = run("git", "log", "--first-parent", "--format=%H", f"{since}..{commit}").split()
    return [
        describe(one)
        for one in merges
        if not succeeds("git", "diff", "--quiet", f"{one}^1", one, "--", *PRODUCTS[product]["parts"])
    ]


def describe(commit):
    """The title of a pull request without its "feat(widget): "."""
    title, _, body = run("git", "log", "-1", "--format=%s%n%b", commit).partition("\n")
    merge = re.fullmatch(r"Merge pull request (#[0-9]+) from .*", title)
    lines = body.strip().splitlines()
    line = f"{lines[0]} ({merge[1]})" if merge and lines else title
    line = re.sub(r"^[a-z]+(\([^)]*\))?!?: ", "", line)
    return line[:1].upper() + line[1:]


def notes(product, since, commit):
    about = PRODUCTS[product]["about"].format(repo=os.environ["GH_REPO"])
    if since is None:
        listed = "The first version."
    else:
        found = "\n".join(f"- {line}" for line in changes(product, since, commit))
        listed = f"Changes since {since}:\n\n{found}"
    return f"{BETA_NOTE}\n\n{about}\n\n{listed}\n"


def tag_for(product, commit):
    return PRODUCTS[product]["prefix"] + run(*PRODUCTS[product]["version"], commit)


def check(product, commit):
    name = PRODUCTS[product]["name"]
    releases = releases_of(product)
    tag = tag_for(product, commit)
    must_be_new(releases, tag, commit)
    newest = releases[0]["tag_name"] if releases else None
    if newest and not changes(product, newest, commit):
        raise Stop(f"Nothing has changed in the {name} since {newest}, so there is no beta to make.")
    since = last_stable(releases, commit)
    checks_passed(product, commit)
    print(f"{tag}: the changes since {since or 'the beginning'} can go out as a beta.")


def must_be_new(releases, tag, commit):
    """Also right before publishing: a stopped run can be started again when a newer release is out."""
    if releases and number(releases[0]["tag_name"]) >= number(tag):
        raise Stop(f"{releases[0]['tag_name']} is already published, and {tag} is not newer. Nothing was changed.")
    if commit_of(tag) not in (None, commit):
        raise Stop(f"The tag {tag} exists and belongs to another commit. Nothing was changed.")


def checks_passed(product, commit):
    """Looks for the newest run on main that checked this product. It counts if the product has not changed since."""
    workflow, job = PRODUCTS[product]["checks"]
    actions = f"repos/{os.environ['GH_REPO']}/actions"
    path = f"{actions}/workflows/{workflow}/runs?branch=main&per_page=100"
    again = "Wait until they are green, then start this workflow again."
    for one in json.loads(run("gh", "api", path))["workflow_runs"]:
        tried = one["head_sha"]
        # Runs of a push and those started by hand, which check everything. The weekly
        # run looks for faults that come from outside: it counts only when it found one.
        weekly_red = one["event"] == "schedule" and one["conclusion"] in ("failure", "timed_out")
        if not (one["event"] in ("push", "workflow_dispatch") or weekly_red) or not is_ancestor(tried, commit):
            continue
        if changes(product, tried, commit):
            break
        if one["status"] != "completed":
            raise Stop(f"The checks of main are still running: {one['html_url']}. {again}")
        if one["conclusion"] != "success":
            raise Stop(f"The checks of main are not green: {one['html_url']}. Repair that first. "
                       f"If it is repaired already, start the workflow {workflow} on main by hand and wait until it is green.")
        # A run is green, too, if it left this product out (D-034). Then the one before says how things are.
        jobs = json.loads(run("gh", "api", f"{actions}/runs/{one['id']}/jobs?per_page=100"))["jobs"]
        if any(each["name"] == job and each["conclusion"] == "success" for each in jobs):
            return
    raise Stop(f"The checks of main have not started for the newest change. {again}")


def beta(product, commit, files):
    releases = releases_of(product)
    tag = tag_for(product, commit)
    must_be_new(releases, tag, commit)
    title = f"{PRODUCTS[product]['name']} {tag.rsplit('v', 1)[1]}{BETA}"
    text = notes(product, last_stable(releases, commit), commit)
    # The release is public only once all files are there; gh sees to that.
    run(
        *["gh", "release", "create", tag, *files, "--target", commit, "--title", title],
        *["--notes", text, "--prerelease", "--latest=false"],
    )
    say(f"{title} is public: https://github.com/{os.environ['GH_REPO']}/releases/tag/{tag}")
    remove(betas(releases))


def remove(replaced):
    for old in replaced:
        run("gh", "release", "delete", old["tag_name"], "--yes")
        say(f"It replaces the beta {old['tag_name']}, whose tag stays.")


def stable(product):
    releases = releases_of(product)
    name = PRODUCTS[product]["name"]
    # Only a beta that is the newest release; an older one was left behind by a stopped run.
    if not releases or betas(releases)[:1] != releases[:1]:
        raise Stop(f"There is no beta of the {name}. Start this workflow with 'beta' first.")
    chosen = betas(releases)[0]
    tag = chosen["tag_name"]
    text = (chosen["body"] or "").replace("\r\n", "\n").replace(BETA_NOTE, "").strip()
    title = (chosen["name"] or tag).removesuffix(BETA) + STABLE
    latest = "true" if product == "widget" else "false"
    run(
        *["gh", "release", "edit", tag, "--title", title, "--notes", text],
        *["--prerelease=false", f"--latest={latest}"],
    )
    say(f"{title} is the stable release now, with the files of the beta: "
        f"https://github.com/{os.environ['GH_REPO']}/releases/tag/{tag}")
    remove(betas(releases)[1:])
    if product == "app":
        keep_widget_latest()
        say("On Google Play the version stays in the internal test: android/RELEASE.md, 'Google Play'.")
    else:
        say("The KDE Store gets nothing from here: upload both files at https://store.kde.org/p/2363221.")


def keep_widget_latest():
    """Links to the "latest release" lead to the widget, so an app must never take that place."""
    widgets = [one["tag_name"] for one in releases_of("widget") if not one["prerelease"]]
    if widgets and run("gh", "api", f"repos/{os.environ['GH_REPO']}/releases/latest", "--jq", ".tag_name") != widgets[0]:
        run("gh", "release", "edit", widgets[0], "--latest")


def say(line):
    print(line)
    if "GITHUB_STEP_SUMMARY" in os.environ:
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
            summary.write(line + "\n\n")


def main(arguments):
    match arguments:
        case ["check", product, commit] if product in PRODUCTS:
            check(product, commit)
        case ["beta", product, commit, *files] if product in PRODUCTS and files:
            beta(product, commit, files)
        case ["stable", product] if product in PRODUCTS:
            stable(product)
        case _:
            raise Stop(__doc__)


if __name__ == "__main__":
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
    try:
        main(sys.argv[1:])
    except Stop as why:
        sys.exit(("::error::" if os.environ.get("GITHUB_ACTIONS") == "true" else "") + str(why))
