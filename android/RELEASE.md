# Making a release of the app

You start the workflow "Release" by hand. GitHub builds the app and, after you approve, signs it and publishes it as a beta. When the beta is good, the same workflow declares it stable.

## Once: the release key

Android installs an update only if it is signed with the same key as the version on the phone. So this key is made once, by the owner, on the own computer, and kept for as long as the app exists. **If it is lost, everyone who installed the app from GitHub must remove it, with all widgets and feeds, to get the next version.** Whoever has key and password can make false updates.

Needs `gh`, `openssl` and a Java JDK (`keytool`, `jarsigner`). Do the four steps in this order.

### 1. Make a protected place on GitHub

An ordinary secret can be read by a workflow on any branch. A secret in the environment `android-release` is given out only to a run on `main`, and only after you have approved it:

```
R=Vondor/Simple-RSS-Atom-Plasma-Feed
gh auth status &&
gh api -X PUT repos/$R/environments/android-release --silent --input - <<END &&
{"reviewers": [{"type": "User", "id": $(gh api user --jq .id)}], "prevent_self_review": false,
 "deployment_branch_policy": {"protected_branches": false, "custom_branch_policies": true}}
END
gh api -X POST repos/$R/environments/android-release/deployment-branch-policies -f name=main -f type=branch --silent
gh api repos/$R/environments/android-release --jq '.protection_rules[] | .type, .reviewers[]?.reviewer.login'
gh api repos/$R/environments/android-release/deployment-branch-policies --jq '.branch_policies[].name'
```

Then open **Settings → Environments → android-release** and untick **Allow administrators to bypass configured protection rules**, if it is there and ticked; there is no command for it.

The last two commands must show `required_reviewers`, your name, `branch_policy` and `main`, and nothing else. If `gh auth status` says that you are not signed in, run `gh auth login` and start again.

Or by clicking: in the repository, **Settings → Environments → New environment**, name `android-release`, **Configure environment**. Tick **Required reviewers**, enter your own name, leave "Prevent self-review" empty, **Save protection rules**. Under **Deployment branches and tags** choose **Selected branches and tags**, then **Add deployment branch or tag rule**, type "Branch", name `main`, **Add rule**. Untick **Allow administrators to bypass configured protection rules**.

### 2. Make the key

```
(umask 077 && command -v openssl && command -v keytool && command -v jarsigner &&
mkdir ~/rssfeed-release-key && cd ~/rssfeed-release-key &&
openssl rand -hex 24 > password.txt &&
keytool -genkeypair -keystore release.jks -storetype PKCS12 -alias rssfeed-release -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Simple RSS Feed" -storepass:file password.txt &&
keytool -exportcert -keystore release.jks -alias rssfeed-release -storepass:file password.txt -file public.cer &&
sha256sum < public.cer | cut -c 1-64 > fingerprint.txt && echo "The key is ready.")
```

If the folder is already there, the commands stop, so they never replace a key. If they stop for another reason before "The key is ready.", nothing uses the new folder yet: give it another name and run them again.

- **Never** put `release.jks` or `password.txt` into a chat, an issue, the repository or a log, and do not open them while sharing the screen. No AI needs them. `fingerprint.txt` is public and may be shared.
- **Back up the whole folder at once**, in two places that are not this computer, for example an encrypted USB stick kept elsewhere and a password manager that stores files. GitHub is no backup: a stored secret cannot be read again.
- Try the backup: `keytool -list -keystore <copy>/release.jks -storepass:file <copy>/password.txt` lists `rssfeed-release`.

### 3. Put its fingerprint into the repository

The workflow signs only with the key whose fingerprint is in `android/release-key.sha256`. In the repository's folder, with nothing else changed there:

```
git fetch origin main && git switch -c claude/rss-release-key origin/main &&
cat ~/rssfeed-release-key/fingerprint.txt >> android/release-key.sha256 &&
git commit -s -m "chore(android): name the release key" android/release-key.sha256 &&
git push -u origin claude/rss-release-key && gh pr create --fill
```

`-s` signs the commit off; without it the check "DCO sign-off" turns red. Merge the pull request once its checks are green. This is done once; the line never changes afterwards.

### 4. Store the key

You can repeat this step at any time, for example when a run says that the key is missing or the password is wrong:

```
R=Vondor/Simple-RSS-Atom-Plasma-Feed
gh auth status && (cd ~/rssfeed-release-key && [ -s release.jks ] && [ -s password.txt ] &&
[ "$(gh api repos/$R/environments/android-release --jq '[.protection_rules[].type] | sort | join(" ")')" = "branch_policy required_reviewers" ] &&
[ "$(gh api repos/$R/environments/android-release/deployment-branch-policies --jq '[.branch_policies[].name] | join(" ")')" = main ] &&
base64 -w0 release.jks | gh secret set RSSFEED_RELEASE_KEYSTORE_BASE64 --env android-release -R $R &&
tr -d '\n' < password.txt | gh secret set RSSFEED_RELEASE_KEYSTORE_PASSWORD --env android-release -R $R &&
echo "The key is stored.") || echo "Not stored. Sign in with 'gh auth login', or do step 1 first."
```

The commands show neither key nor password. They store nothing while the place from step 1 has no protection.

**Before the first upload to Google Play:** Play asks whether Google should make the key for the installed app or use this one. With a key of Google's own, someone who has the app from GitHub cannot update from Play, or the other way round, without removing it first. This cannot easily be changed later.

## A new beta

1. Open [Release](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/actions/workflows/release.yml) under Actions and click **Run workflow**. Leave the branch on `main`, choose **Android app** and **beta**, click **Run workflow**. It checks and builds the newest `main` for about 15 minutes.
2. **Approve it.** Open the run, click **Review deployments**, tick `android-release` and click **Approve and deploy**. Approve only a release you started yourself. **This makes the beta public:** GitHub signs the app and publishes "Android app <number> (beta)" with the `.apk` and its source.
3. **Try it.** Install the `.apk` from [Releases](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/releases) over the version on your phone: widgets and feeds must still be there.

The new beta replaces the one before and lists all changes since the last stable version. Its text can be changed on the release page ("Edit"); leave title and "Set as a pre-release" as they are, the workflow knows the beta by them.

## Stable

Run the workflow again with **Android app** and **stable**. If a run for a newer beta still waits for your approval, approve or reject it first; "stable" waits for it. It builds nothing: the beta loses its mark and is the stable release from then on, with the same number and files. This needs no key and no approval. The Plasma widget stays the repository's "latest release".

## Google Play

The run of the beta shows three lines under its summary. Run them in the repository's folder, on the newest `main`. They download the unsigned bundle and sign it on your computer; then upload `Simple-RSS-Feed-<number>.aab` from the folder `rssfeed-play-<number>` in the Play Console. The bundle is there for 90 days. GitHub does not sign it, because everyone can download a run's files.

## If it stops

Its message says why, and nothing was published:

- The key is missing or cannot be opened: do "Store the key" above, then choose "Re-run failed jobs" in the stopped run and approve it again.
- The fingerprint is missing: do "Put its fingerprint into the repository" above, then start again.
- It is another key: use the folder from your backup for "Store the key". Never change the fingerprint after the first release.
- GitHub refuses the tag, or the run is older than the newest release: start a new beta instead of repeating the run.
- Nothing has changed, or the checks of `main` are not green: the message says what to wait for or to repair.

A bad beta: delete it on the release page and make a new one after the repair. A published number is never used for another version.

## F-Droid

Nothing has been handed in. `fdroid/de.serpentsoftware.simplerssfeed.yml` is a draft of the description F-Droid would need. F-Droid builds the app itself from the tag and signs with a key of its own, so its version and the one from GitHub cannot update each other either. New versions are named there by hand, so that no beta gets in.

To check the draft after a change, in a copy of F-Droid's `fdroiddata`: `fdroid lint` and `fdroid build -l de.serpentsoftware.simplerssfeed`.
