#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Starts an emulator with plain Android (no Google apps), runs the tests that
# need a phone on it, and stops it again. Uses Google's own SDK tools only.
#
# Usage:  sh android/tools/emulator-test.sh <API level> [1|2]
#           28 = Android 9, 36 = Android 16, 37.0 = Android 17. With 1 or 2 only that half of the
#           tests; Android's test runner decides which test is in which half.
# Needs:  ANDROID_HOME, Java, /dev/kvm that this user may use.
# Leaves: build/emulator-<API level>.log, and in build/widget-test-<API level>/ the
#         pictures the widget tests took and times.txt with what they measured.

set -eu
api=$1
half=${2:-}
case "${half}" in
    "") set -- ;;
    1 | 2)
        set -- -Pandroid.testInstrumentationRunnerArguments.numShards=2 \
            "-Pandroid.testInstrumentationRunnerArguments.shardIndex=$((half - 1))"
        ;;
    *)
        echo "The second word is 1, 2 or nothing, not ${half}." >&2
        exit 1
        ;;
esac
cd "$(dirname "$0")/.."
bin="${ANDROID_HOME}/cmdline-tools/latest/bin"
image="system-images;android-${api};default;x86_64"
avd="start-test-${api}"
serial="emulator-5554"
adb="${ANDROID_HOME}/platform-tools/adb"
# avdmanager and the emulator look in different folders when XDG_CONFIG_HOME is
# set, as on GitHub, so name one for both.
export ANDROID_AVD_HOME="${PWD}/build/avd"
mkdir -p build "${ANDROID_AVD_HOME}"
log="build/emulator-${api}.log"

yes | "${bin}/sdkmanager" --install platform-tools emulator "${image}" > /dev/null
echo no | "${bin}/avdmanager" create avd --force --name "${avd}" --package "${image}" --device pixel_6

"${ANDROID_HOME}/emulator/emulator" -avd "${avd}" -port 5554 -no-window -no-audio -no-boot-anim \
    -no-snapshot -no-metrics -gpu swiftshader_indirect -accel on > "${log}" 2>&1 &
emulator=$!
trap '"${adb}" -s "${serial}" emu kill >/dev/null 2>&1 || true; wait "${emulator}" || true' EXIT

waited=0
until [ "$("${adb}" -s "${serial}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
    if ! kill -0 "${emulator}" 2>/dev/null || [ "${waited}" -ge 480 ]; then
        echo "::error::the emulator did not start; its last lines:"
        tail -n 40 "${log}"
        exit 1
    fi
    sleep 5
    waited=$((waited + 5))
done
echo "Android $("${adb}" -s "${serial}" shell getprop ro.build.version.release | tr -d '\r') started after ${waited} s"
"${adb}" -s "${serial}" shell input keyevent 82
for animation in window_animation_scale transition_animation_scale animator_duration_scale; do
    "${adb}" -s "${serial}" shell settings put global "${animation}" 0
done
# After a slow start Android may say that its own home screen does not respond.
# That dialog lies above every app until someone presses a button, so none may
# open from here on, and one that is open goes with the app it is about. It can
# wait behind another window and come to the front only during the tests, so
# look at all windows, not only at the front one. Android refuses to force-stop
# parts of itself, but "am crash" ends them, and it starts them again. This app
# is not started yet; if it crashes or hangs later, its test still fails.
"${adb}" -s "${serial}" shell settings put global hide_error_dialogs 1
sleep 2
tries=0
while [ "${tries}" -lt 12 ]; do
    stuck=$("${adb}" -s "${serial}" shell dumpsys window windows | tr -d '\r' |
        sed -n 's/.*Window{[^}]*Application Not Responding: \([A-Za-z0-9_.]*\).*/\1/p' | sort -u)
    if [ -z "${stuck}" ]; then break; fi
    for app in ${stuck}; do
        # Android's own core: ending it would restart the whole phone.
        if [ "${app}" = system ]; then continue; fi
        echo "Closing Android's dialog that ${app} does not respond."
        "${adb}" -s "${serial}" shell am force-stop "${app}" < /dev/null
        "${adb}" -s "${serial}" shell am crash "${app}" < /dev/null || true
    done
    sleep 10
    tries=$((tries + 1))
done
if [ -n "${stuck}" ]; then echo "::warning::Android's dialog is still open for: $(echo "${stuck}" | tr '\n' ' ')"; fi
# Room for the whole run: the widget tests search the log for transfer errors.
"${adb}" -s "${serial}" logcat -G 16M

# All tests together take about 13 minutes, on a slow machine twice that. One
# that hangs would otherwise use up the time of the whole job, and nobody would
# learn which one it was.
say_what_hangs() {
    echo "::error::the tests did not end within 25 minutes; the last ones, and what the app is doing:"
    "${adb}" -s "${serial}" logcat -d -v time -s TestRunner:I | grep -E 'started:|finished:|failed:' | tail -n 6
    "${adb}" -s "${serial}" root > /dev/null
    "${adb}" -s "${serial}" wait-for-device
    app=$("${adb}" -s "${serial}" shell pidof io.github.vondor.simplerssfeed.test | tr -d '\r')
    "${adb}" -s "${serial}" shell kill -3 "${app}"
    sleep 5
    trace=$("${adb}" -s "${serial}" shell ls -t /data/anr | head -n 1 | tr -d '\r')
    "${adb}" -s "${serial}" shell cat "/data/anr/${trace}" |
        grep -E -A 25 '^"(main|Instr:)' | cut -c 1-200 | head -n 80
}
result=0
ANDROID_SERIAL="${serial}" sh tools/gradle.sh --console=plain :app:connectedDebugAndroidTest "$@" &
tests=$!
waited=0
while kill -0 "${tests}" 2>/dev/null; do
    if [ "${waited}" -ge 1500 ]; then
        say_what_hangs || true
        kill "${tests}"
        break
    fi
    sleep 5
    waited=$((waited + 5))
done
wait "${tests}" || result=$?

# Also after a failure, because the pictures and times explain it.
widget="build/widget-test-${api}"
rm -rf "${widget}"
"${adb}" -s "${serial}" pull /data/local/tmp/widget-test "${widget}" || echo "The widget tests left no pictures."
mkdir -p "${widget}"
"${adb}" -s "${serial}" logcat -d -v raw -s WidgetTrial:I > "${widget}/times.txt" || true
echo "What the widget tests measured:"
cat "${widget}/times.txt"
echo "Tests that ran${half:+ in half ${half} of 2}:"
find app/build/outputs/androidTest-results -name 'TEST-*.xml' -exec grep -h '<testcase' {} + | wc -l
if [ "${result}" -ne 0 ]; then
    # Gradle names only a report file, which nobody can open from the log.
    echo "Tests that failed:"
    find app/build/outputs/androidTest-results -name 'TEST-*.xml' -exec \
        grep -h -B 1 -A 12 '<failure' {} + | cut -c 1-300 || true
    # When the app itself ended, the tests say only that. Android keeps the reason.
    echo "Crashes that Android has noted:"
    "${adb}" -s "${serial}" logcat -d -b crash -v time | tail -n 60 | cut -c 1-300 || true
    "${adb}" -s "${serial}" logcat -d -v time | grep -E 'ActivityManager.*(Killing|has died|ANR in).*simplerssfeed' | tail -n 5 || true
fi
exit "${result}"
