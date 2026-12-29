# Making a release of the app

GitHub builds and signs the app. It becomes public only when a person clicks "Publish release".

## Once: the release key

Android installs an update only if it is signed with the same key as the version on the phone. So this key is made once, by the owner, on the own computer, and kept for as long as the app exists. **If it is lost, everyone who installed the app from GitHub must remove it, with all widgets and feeds, to get the next version.** Whoever has key and password can make false updates.

Needs `gh` (signed in), `openssl` and `keytool` (part of Java):

```
R=Vondor/Simple-RSS-Atom-Plasma-Feed
(umask 077 && mkdir -m 700 ~/rssfeed-release-key && cd ~/rssfeed-release-key &&
openssl rand -hex 24 > password.txt &&
keytool -genkeypair -keystore release.jks -storetype PKCS12 -alias rssfeed-release -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Simple RSS Feed" -storepass:file password.txt &&
[ -s release.jks ] && [ -s password.txt ] &&
base64 -w0 release.jks | gh secret set RSSFEED_RELEASE_KEYSTORE_BASE64 -R $R &&
tr -d '\n' < password.txt | gh secret set RSSFEED_RELEASE_KEYSTORE_PASSWORD -R $R)
```

The commands show neither key nor password, and stop if the folder is already there, so they never replace a key.

- **Never** put `release.jks` or `password.txt` into a chat, an issue, the repository or a log, and do not open them while sharing the screen. No AI needs them.
- **Back up the whole folder at once**, in two places that are not this computer, for example an encrypted USB stick kept elsewhere and a password manager that stores files. GitHub is no backup: a stored secret cannot be read again.
- Try the backup: `keytool -list -keystore <copy>/release.jks -storepass:file <copy>/password.txt` lists `rssfeed-release`. The fingerprint it shows is public and may be shared.

**Before the first upload to Google Play:** Play asks whether Google should make the key for the installed app or use this one. With a key of Google's own, someone who has the app from GitHub cannot update from Play, or the other way round, without removing it first. This cannot easily be changed later.

## Each release

1. **Make the release pull request.** On a new branch from the newest `main`, run `sh android/tools/next-version.sh --write` and commit `android/version.properties`, nothing else. The number holds the date in UTC and counts the day's merges, so merge on the same day and before any other pull request.
2. **Merge it** once its checks are green. This starts the workflow "Android release", which takes about 15 minutes. It stops with a message, and makes nothing public, when
   - the key is not stored: store it as above, then choose "Re-run all jobs" in the stopped run;
   - the number is wrong because another merge came first or midnight passed: start again at step 1;
   - a check fails: fix it in a pull request of its own, then start again at step 1.
3. **Try it.** Wait until the workflow "Android" is green for the same commit, too; it holds the tests on Android 9 and 16. Then open [Releases](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/releases), where the draft `android-v<number>` is visible only to people who may write to the repository. Install its `.apk` over the version on your phone: widgets and feeds must still be there.
4. **Publish it.** In the draft, choose "Edit", write what is new, leave "Set as a pre-release" ticked and click **Publish release**. The tick keeps the Plasma widget as the repository's "latest release". GitHub now sets the tag `android-v<number>`, which does not start the widget's release.
5. **Google Play:** the workflow's run page has the file `simple-rss-feed-bundle-for-google-play` for 90 days. Unpack it and upload the `.aab` in the Play Console.

Not good? Delete the draft; nothing was public. A published number is never used again: make a new release instead.

By hand: "Run workflow" on "Android release" works only while the release merge is the newest commit on `main`.

## F-Droid

Nothing has been handed in. `fdroid/io.github.vondor.simplerssfeed.yml` is a draft of the description F-Droid would need. F-Droid builds the app itself from the tag, reads the number from `version.properties`, and signs with a key of its own, so its version and the one from GitHub cannot update each other either.

To check the draft after a change, in a copy of F-Droid's `fdroiddata`: `fdroid lint` and `fdroid build -l io.github.vondor.simplerssfeed`.
