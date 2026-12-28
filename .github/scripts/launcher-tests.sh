#!/usr/bin/env bash
# Runs the launcher tests on the emulator the CI runner started.
#
# The runner calls the emulator booted as soon as Android reports boot
# complete, which can come before the home screen is up. On some of those
# early starts UiAutomator sees no window at all (not even system Settings
# while it is on screen) for the whole run, so every UI test fails while the
# app itself starts and draws. Three such tries on 2026-12-04 all took 7-8 s
# to take the runner's unlock key press, against 0.1-0.3 s for good starts.
#
# So the tests wait until a window has focus and UiAutomator can read the
# screen, restarting the emulator when it can't. A failed first try still
# saves what the emulator showed and restarts it once before a second try;
# a real failure fails both. What each restart saw is uploaded from
# app/build/reports/emulator.
set -u
export PATH="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/platform-tools:$PATH"

tests() {
  ./gradlew :app:connectedOfflineDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.supernovaDisposable=true
}

# Even logcat -d waits indefinitely when the emulator disappears.
bounded_adb() {
  timeout -k 5 20 adb "$@"
}

# A window has focus, and a UiAutomator dump finds something on the screen.
ready() {
  timeout -k 5 180 sh -c 'until adb shell dumpsys window | grep -q "mCurrentFocus=Window{"; do sleep 2; done' ||
    return 1
  bounded_adb shell input keyevent 82
  for _ in 1 2 3 4 5 6; do
    bounded_adb shell rm -f /sdcard/window.xml
    bounded_adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1
    bounded_adb shell cat /sdcard/window.xml 2>/dev/null | grep -q "<node" && return 0
    sleep 5
  done
  return 1
}

# What the emulator showed, for the run's test-results artifact.
save() {
  out=app/build/reports/emulator/$1
  mkdir -p "$out"
  cp -R app/build/outputs/androidTest-results "$out/" 2>/dev/null
  if [[ $(bounded_adb get-state 2>/dev/null) != device ]]; then
    echo "::error title=Emulator disconnected::Cannot collect device logs or reboot. Available test results are in emulator/$1."
    exit 1
  fi
  bounded_adb exec-out screencap -p > "$out/screen.png"
  bounded_adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 && bounded_adb pull /sdcard/window.xml "$out/" >/dev/null
  bounded_adb shell dumpsys window windows > "$out/windows.txt"
  bounded_adb shell dumpsys accessibility > "$out/accessibility.txt"
  bounded_adb logcat -d > "$out/logcat.txt"
}

restart() {
  bounded_adb reboot || return 1
  timeout -k 5 60 adb wait-for-disconnect
  timeout -k 5 300 sh -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
}

# Up to two restarts for an emulator that isn't ready.
settle() {
  for n in 1 2; do
    ready && return 0
    save "not-ready-$n"
    echo "::warning title=Emulator restarted::The emulator wasn't ready for the tests (restart $n of 2). What it showed is in emulator/not-ready-$n of the test-results artifact."
    restart || exit 1
  done
  ready || echo "::warning title=Emulator not ready::Still not ready after two restarts; the tests run anyway."
}

settle
tests && exit 0

save first-try
echo "::warning title=Launcher tests retried::The first try failed, so the emulator restarted; the result below is the second try's. The first try's screen and logs are in emulator/first-try of the test-results artifact."
restart || exit 1
settle
tests
