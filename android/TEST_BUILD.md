# Test version on your own phone

After each merge that changes the app, the workflow "Android test build" builds a test version. It is called "Simple RSS Feed (Test)" and has an id of its own, so it can stand beside the version from a store. A newer test version installs over the older one and keeps your widgets and feeds.

## Install or update

Needs `gh` (signed in) and `adb` on the computer, and the phone connected with USB debugging on:

```
R=Vondor/Simple-RSS-Atom-Plasma-Feed
rm -rf /tmp/rssfeed-test
RUN=$(gh run list -R $R -w android-test-build.yml -b main -s success -L 20 --json databaseId,event -q '[.[]|select(.event=="push" or .event=="workflow_dispatch")][0].databaseId // empty')
[ -n "$RUN" ] && gh run download "$RUN" -R $R -n simple-rss-feed-test -D /tmp/rssfeed-test &&
adb push /tmp/rssfeed-test/Simple-RSS-Feed-Test.apk /sdcard/Download/
```

On the phone, open the folder "Download" in the file app and tap `Simple-RSS-Feed-Test.apk`. Android asks once whether the file app may install apps.

"no valid artifacts found" means that there was no test key when that build ran, or that the build is older than 90 days. With the key stored, start a new one with `gh workflow run android-test-build.yml -R Vondor/Simple-RSS-Atom-Plasma-Feed`.

## The test key

It signs test versions only, never a release. The owner makes it once, on the own computer:

```
R=Vondor/Simple-RSS-Atom-Plasma-Feed
mkdir -m 700 ~/rssfeed-test-key && cd ~/rssfeed-test-key &&
openssl rand -hex 24 > password.txt &&
keytool -genkeypair -keystore test.jks -storetype PKCS12 -alias rssfeed-test -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Simple RSS Feed Test" -storepass:file password.txt &&
[ -s test.jks ] && [ -s password.txt ] &&
base64 -w0 test.jks | gh secret set RSSFEED_TEST_KEYSTORE_BASE64 -R $R &&
tr -d '\n' < password.txt | gh secret set RSSFEED_TEST_KEYSTORE_PASSWORD -R $R
```

Keep a copy of the folder. With another key, the test version must be removed from the phone before the next one installs, and its widgets and feeds go with it.
