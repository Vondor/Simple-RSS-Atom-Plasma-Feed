# Simple RSS Feed for Android

The Android version of the RSS Feed Plasmoid: a home screen widget that merges any number of RSS and Atom feeds into one list, newest first. It needs Android 9 or newer.

**Install:** open the newest release named "Android app … (stable)" on the [release page](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/releases) with your phone, tap the file ending in `.apk` and allow your browser to install apps when Android asks. Updates work the same way; widgets and feeds stay. A version in Google Play is being tested and not public yet. The two cannot update each other.

**Become a tester on Google Play**, with the Google account of your phone in all three steps:

1. Join the [testers' group](https://groups.google.com/g/serpentsoftware), or scan the code below.
2. Open the [test page](https://play.google.com/apps/testing/de.serpentsoftware.simplerssfeed) and agree to become a tester. If it says that the app is not available for your account, step 1 is missing or a few minutes too fresh.
3. Follow the link to Google Play there and install the app.

Only the group's managers see who is a member, and you can leave at any time; our [privacy policy](store/PRIVACY.md) says more.

<img src="store/testers-qr.svg" alt="QR code: the testers' group" width="160">

**Problems and ideas:** [open an issue](https://github.com/Vondor/Simple-RSS-Atom-Plasma-Feed/issues) (public; leave out private feed addresses) or write to dev@serpentsoftware.de. If the widget does not refresh while the phone is locked, allow the app to use the battery without restrictions in the phone's settings.

It does the same as the Plasma widget: search, hidden words, title, refresh interval, several independent widgets. No login, no ads, no tracking, no server. Where Android forces a difference, see [`AGENTS.md`](AGENTS.md), "Differences from the Plasma widget".

Licence: GPL-3.0-or-later, with an additional permission for app stores: [`LICENSE-APP-STORE.md`](LICENSE-APP-STORE.md).

## Build and check

Needs Java 21 and the Android SDK (`ANDROID_HOME`) with `platforms;android-37.1` and `build-tools;36.0.0`. Run in this folder:

```
sh tools/gradle.sh -p core test         # feed logic and loading; needs no Android SDK
python3 tools/export-golden.py --check  # the test data still matches the widget (PySide6 6.12)
sh tools/gradle.sh :app:testDebugUnitTest        # storage and refresh, without a phone
sh tools/gradle.sh :app:assembleDebug            # test version, app/build/outputs/apk/debug/app-debug.apk
sh tools/gradle.sh :app:lintDebug :app:lintRelease
sh tools/gradle.sh checkDependencies             # only approved, free libraries (every build runs it too)
sh tools/ktlint.sh                      # code style; --format fixes it
sh tools/test-build-version.sh          # version number
sh tools/emulator-test.sh 36            # tests app and widget on Android 16 (28: Android 9, 37.0: Android 17); needs /dev/kvm
```

Name, application id and addresses are in `brand.properties`. The version number comes from git (`tools/build-version.sh`); `version.properties` is only for a source archive without git. `python3 tools/test-play-upload.py` tests the upload to Google Play against a stand-in. Releases: [`RELEASE.md`](RELEASE.md). GitHub runs the same checks (`.github/workflows/android.yml`) when something in this folder changes.
