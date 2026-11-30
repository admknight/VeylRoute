#!/usr/bin/env bash
set -euo pipefail
# Run on a disposable GitHub-hosted x86_64 runner; no real VPN starts, no production credentials.
sdk="$ANDROID_HOME"
sm="$sdk/cmdline-tools/latest/bin/sdkmanager"
avdm="$sdk/cmdline-tools/latest/bin/avdmanager"
export PATH="$sdk/platform-tools:$sdk/emulator:$PATH"
test -c /dev/kvm
sudo chmod a+rw /dev/kvm
image='system-images;android-35;google_apis;x86_64'
"$sm" --sdk_root="$sdk" 'emulator' 'platform-tools' "$image"
printf 'no\n' | "$avdm" create avd --force --name veylroute-ui --package "$image" --device 'pixel_6'
emulator -avd veylroute-ui -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > "$RUNNER_TEMP/veylroute-emulator.log" 2>&1 &
emu=$!
trap 'adb emu kill >/dev/null 2>&1 || true; kill "$emu" 2>/dev/null || true' EXIT
timeout 240 adb wait-for-device
for _ in $(seq 1 90); do
  if [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; then break; fi
  sleep 3
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell input keyevent 82
adb shell wm size 1080x2160
adb shell wm density 420
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
cd platforms/android
gradle --no-daemon :app:connectedGithubDebugAndroidTest
mkdir -p ui-evidence
for f in dashboard-connected.png dashboard-details.png; do
  adb exec-out run-as com.admknight.veylroute cat "files/$f" > "ui-evidence/$f"
  test -s "ui-evidence/$f"
done
adb shell wm size reset
adb shell wm density reset
