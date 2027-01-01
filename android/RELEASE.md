# Making a release of the app

You start the workflow "Release" by hand. GitHub builds the app and, after you approve, signs it, sends it to Google Play's internal test and publishes it on GitHub as a beta. When the beta is good, the same workflow declares it stable.

## Once: the key

The app has a key of its own, which signs no other app, so a stolen key harms one app at most. Android installs an update from GitHub only if it has the same signature as the version on the phone, so the key has to be kept for as long as the app exists. **If it is lost, everyone who installed the app from GitHub must remove it, with all widgets and feeds, to get the next version.** Whoever has key and passwords can make false updates.

Needs `gh` and a Java JDK (`keytool`). First make the key, once:

```
(umask 077 && mkdir -p ~/play-upload-keys && mkdir ~/play-upload-keys/Simple-RSS-Atom-Plasma-Feed &&
cd ~/play-upload-keys/Simple-RSS-Atom-Plasma-Feed && openssl rand -hex 24 > password.txt &&
keytool -genkeypair -keystore upload.p12 -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=SerpentSoftware" -storepass:file password.txt &&
keytool -exportcert -keystore upload.p12 -alias upload -storepass:file password.txt | sha256sum)
```

It never replaces a key: if the folder is there, it stops. The number at the end is the public fingerprint. It has to be in `android/release-key.sha256` on `main` before the first beta.

An ordinary secret can be read by a workflow on any branch. A secret in the environment `android-release` is given out only to a run on `main`, and only after you have approved it. So make that place, then store the key there:

```
KEY=~/play-upload-keys/Simple-RSS-Atom-Plasma-Feed
R=Vondor/Simple-RSS-Atom-Plasma-Feed
E=android-release
gh auth status && { [ -s "$KEY/upload.p12" ] && [ -s "$KEY/password.txt" ] || { echo "There is no key in $KEY."; false; }; } &&
gh api -X PUT repos/$R/environments/$E --silent --input - <<END &&
{"reviewers": [{"type": "User", "id": $(gh api user --jq .id)}], "prevent_self_review": false,
 "deployment_branch_policy": {"protected_branches": false, "custom_branch_policies": true}}
END
{ gh api -X POST repos/$R/environments/$E/deployment-branch-policies -f name=main -f type=branch --silent || true; } &&
[ "$(gh api repos/$R/environments/$E --jq '[.protection_rules[].type] | sort | join(" ")')" = "branch_policy required_reviewers" ] &&
[ "$(gh api repos/$R/environments/$E/deployment-branch-policies --jq '[.branch_policies[].name] | join(" ")')" = main ] &&
base64 -w0 "$KEY/upload.p12" | gh secret set SIGNING_KEYSTORE_B64 --env $E -R $R &&
gh secret set SIGNING_KEY_ALIAS --env $E -R $R --body upload &&
tr -d '\n' < "$KEY/password.txt" | gh secret set SIGNING_STORE_PASSWORD --env $E -R $R &&
tr -d '\n' < "$KEY/password.txt" | gh secret set SIGNING_KEY_PASSWORD --env $E -R $R &&
gh secret list --env $E -R $R || echo "Stopped: not everything was stored."
```

It shows neither key nor password. **It worked** if the list at the end shows four names that start with `SIGNING_`. It stores nothing while the place has no protection. You can repeat it at any time.

Then open **Settings → Environments → android-release** and untick **Allow administrators to bypass configured protection rules**, if it is there and ticked; there is no command for it.

- **Never** put the key file or a password into a chat, an issue, the repository or a log. No AI needs them.
- **Keep a backup** of the folder in two places that are not this computer. GitHub is no backup: a stored secret cannot be read again.
- The workflow signs with no other key: its public fingerprint is in `android/release-key.sha256`. That line never changes after the first release.

## A new beta

1. Open [Release](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/actions/workflows/release.yml) under Actions and click **Run workflow**. Leave the branch on `main`, choose **Android app** and **beta**, click **Run workflow**. It checks and builds the newest `main` for about 15 minutes.
2. **Approve it.** Open the run, click **Review deployments**, tick `android-release` and click **Approve and deploy**. Approve only a release you started yourself. **This makes the beta public:** GitHub signs the app, sends it to Google Play's internal test (see below) and publishes "Android app <number> (beta)" with the `.apk` and its source.
3. **Try it.** Install the `.apk` from [Releases](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/releases) over the version on your phone: widgets and feeds must still be there.

The new beta replaces the one before and lists all changes since the last stable version. Its text can be changed on the release page ("Edit"); leave title and "Set as a pre-release" as they are, the workflow knows the beta by them.

## Stable

Run the workflow again with **Android app** and **stable**. If a run for a newer beta still waits for your approval, approve or reject it first; "stable" waits for it. It builds nothing: the beta loses its mark and is the stable release from then on, with the same number and files. This needs no key and no approval, and changes nothing on Google Play. The Plasma widget stays the repository's "latest release".

## Google Play

Each beta goes to the **internal test**: up to 100 people whom you name, no waiting time. Nothing goes further by itself. For the public store, Google asks a new personal account for a closed test with 12 people over 14 days first.

**Set up once.** After that every beta goes there by itself, the very first version included (tried with 0.261230.8):

1. In the [Play Console](https://play.google.com/console) choose **Create app**: name "Simple RSS Feed", package name `de.serpentsoftware.simplerssfeed` (it can never be changed), default language English (United Kingdom), app, free.
2. Make a service account for this app alone: Google Cloud Console, a project (one for all your apps is fine), enable "Google Play Android Developer API", create the service account and a JSON key for it.
3. Play Console → **Users and permissions**: invite the service account's address and give it this app with the right to release to testing tracks, and nothing more.
4. `gh secret set PLAY_SERVICE_ACCOUNT_JSON --env android-release -R Vondor/Simple-RSS-Atom-Plasma-Feed < <the JSON file>`, then delete the file.
5. **Testing → Internal testing → Testers**: choose your list, save, and open the link shown there on the phone.

**The closed test** is for people from outside; they join the [testers' group](https://groups.google.com/g/serpentsoftware) by themselves. The workflow sends nothing there. When you like a version in the internal test, open its release in the Play Console and choose **Promote release → Closed testing**. Set up once under **Testing → Closed testing → Testers**: the group's address, dev@serpentsoftware.de for feedback. The group must let anyone join and show its members only to its managers, as `store/PRIVACY.md` says. Whoever is in the internal test has to leave it before the closed one works for them.

If the upload fails, repair what the run names and choose "Re-run failed jobs" (see below). If that never helps, there is a way by hand: the run has the file `simple-rss-feed-google-play` under "Artifacts", at the bottom of its page, for 90 days. Unpack it and upload the `.aab` under **Internal testing → Create new release**. A note that the version number is very high is harmless.

An upload also sends other changes of this app that wait in the Play Console, so leave nothing half-finished there. If Google is just reviewing something, the run stops and changes nothing.

While the app's set-up in the Play Console is unfinished, Google takes a new version only as a draft. The run says so, and you release it with one click under **Internal testing**. The answers for the set-up are in `store/FORMS.md`.

**Which version is which.** Google signs the version from Play with a key of its own. So the one from GitHub and the one from Play cannot update each other: remove one before you install the other. The test version ("Simple RSS Feed (Test)") is an app of its own and stays beside both.

**From the test version to Play:** the new app starts with its preset feed and has no widget yet; feeds and settings are not taken over. Install it, put its widget on the home screen, and copy the feed addresses from the old widget's settings into the new one's. Then remove the test version; its widgets go with it.

## If it stops

Its message says why, and nothing was published on GitHub:

- The key is missing or cannot be opened: do "Once: the key" above, then choose "Re-run failed jobs" in the stopped run and approve it again.
- There is no fingerprint: put it into `android/release-key.sha256` and start a new beta; "Re-run failed jobs" would still use the old file.
- It is another key: do "Once: the key" with the right key file. Never change the fingerprint after the first release.
- Google Play refuses the version or does not answer: nothing was published on GitHub either. Repair what the message names, or try later, then choose "Re-run failed jobs" and approve it again.
- GitHub refuses the tag, or the run is older than the newest release: start a new beta instead of repeating the run.
- Nothing has changed, or the checks of `main` are not green: the message says what to wait for or to repair.

A bad beta: delete it on the release page and make a new one after the repair. A published number is never used for another version.

## F-Droid

Nothing has been handed in. `fdroid/de.serpentsoftware.simplerssfeed.yml` is a draft of the description F-Droid would need. F-Droid builds the app itself from the tag and signs with a key of its own, so its version and the one from GitHub cannot update each other either. New versions are named there by hand, so that no beta gets in.

To check the draft after a change, in a copy of F-Droid's `fdroiddata`: `fdroid lint` and `fdroid build -l de.serpentsoftware.simplerssfeed`.
