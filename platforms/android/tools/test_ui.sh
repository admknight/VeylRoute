#!/usr/bin/env bash
set -euo pipefail
# Run on a disposable GitHub-hosted x86_64 runner; no real VPN starts, no production credentials.
sdk="$ANDROID_HOME"
sm="$sdk/cmdline-tools/latest/bin/sdkmanager"
avdm="$sdk/cmdline-tools/latest/bin/avdmanager"
export PATH="$sdk/platform-tools:$sdk/emulator:$PATH"
mkdir -p platforms/android/ui-evidence
evidence="$PWD/platforms/android/ui-evidence"
# Ubuntu 24.04 is pinned in the UI job. Install the shared host dependencies in one pass.
# The emulator wrapper supplies the SDK's private Qt, GLES and Android libraries.
sudo apt-get update -qq
sudo apt-get install -y --no-install-recommends \
  libpulse0 libasound2t64 libgl1 libegl1 libgbm1 libdrm2 libnss3 \
  libx11-6 libx11-xcb1 libxext6 libxcomposite1 libxdamage1 libxfixes3 \
  libxi6 libxrandr2 libxrender1 libxtst6 libxcb-cursor0 \
  libxcb-xinerama0 libxcb-xkb1 libxkbcommon0 libxkbcommon-x11-0
test -c /dev/kvm
sudo chmod a+rw /dev/kvm
test -r /dev/kvm && test -w /dev/kvm
image='system-images;android-35;google_apis;x86_64'
"$sm" --sdk_root="$sdk" 'emulator' 'platform-tools' "$image"
# Force avdmanager and emulator to use the same directory instead of runner defaults.
export ANDROID_USER_HOME="$RUNNER_TEMP/veylroute-android-home"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
unset ANDROID_SDK_HOME
mkdir -p "$ANDROID_AVD_HOME"
avd_dir="$ANDROID_AVD_HOME/veylroute-ui.avd"
avd_ini="$ANDROID_AVD_HOME/veylroute-ui.ini"
"$avdm" create avd --force --name veylroute-ui --package "$image" --device 'pixel_6' --path "$avd_dir" <<<no
test -s "$avd_dir/config.ini"
# Register the real generated AVD if the SDK manager did not write its pointer
# in the explicit emulator home. No synthetic device configuration is created.
if [[ ! -s "$avd_ini" ]]; then
  printf 'avd.ini.encoding=UTF-8\npath=%s\npath.rel=avd/veylroute-ui.avd\ntarget=android-35\n' "$avd_dir" > "$avd_ini"
fi
grep -Fx "path=$avd_dir" "$avd_ini"
cp "$avd_ini" "$evidence/avd-registration.ini"
cp "$avd_dir/config.ini" "$evidence/avd-config.ini"
emu_bin="$sdk/emulator/emulator"
"$emu_bin" -list-avds | tee "$evidence/avd-list.txt"
grep -Fx 'veylroute-ui' "$evidence/avd-list.txt"
qemu="$sdk/emulator/qemu/linux-x86_64/qemu-system-x86_64"
test -x "$emu_bin" && test -x "$qemu"
# Diagnostic only: a bare ldd of QEMU omits the wrapper's private library search path.
# Record resolution with SDK paths, but let the real launcher determine readiness.
sdk_libs="$(find "$sdk/emulator/lib64" -type f -name '*.so*' -printf '%h\n' | sort -u | paste -sd: -)"
env LD_LIBRARY_PATH="$sdk_libs" ldd "$qemu" > "$evidence/emulator-runtime-libraries.txt" 2>&1 || true
"$emu_bin" -version 2>&1 | tee "$evidence/emulator-version.txt"
"$emu_bin" -accel-check 2>&1 | tee "$evidence/emulator-acceleration.txt"
df -h "$HOME" "$sdk"
adb start-server
export ANDROID_SERIAL=emulator-5554
gpu_help="$("$emu_bin" -help-gpu 2>&1 || true)"
printf '%s\n' "$gpu_help" > "$evidence/emulator-gpu-help.txt"
gpu=swiftshader
if printf '%s\n' "$gpu_help" | grep -Eq '(^|[^a-z_])software([^a-z_]|$)'; then
  gpu=software
elif ! printf '%s\n' "$gpu_help" | grep -Eq '(^|[^a-z_])swiftshader([^a-z_]|$)'; then
  gpu=swiftshader_indirect
fi
log="$evidence/emulator.log"
echo "Starting Android emulator: GPU $gpu, KVM acceleration, port 5554"
"$emu_bin" -avd veylroute-ui -port 5554 -accel on -no-window -no-audio -no-boot-anim -no-snapshot -gpu "$gpu" -memory 2048 -cores 2 -verbose > "$log" 2>&1 &
emu=$!
cleanup() {
  local rc=$?
  trap - EXIT
  if [[ "$rc" -ne 0 ]]; then
    adb devices -l || true
    tail -n 100 "$log" || true
    timeout 15 adb logcat -d -t 400 > "$evidence/adb-logcat.txt" 2>&1 || true
  fi
  timeout 15 adb emu kill >/dev/null 2>&1 || true
  kill "$emu" 2>/dev/null || true
  exit "$rc"
}
trap cleanup EXIT
ready=false
# Bound both ADB registration and Android system boot, with useful periodic diagnostics.
deadline=$((SECONDS + 600))
next_report=0
while (( SECONDS < deadline )); do
  if ! kill -0 "$emu" 2>/dev/null; then
    echo "::error::Emulator exited before Android boot completed."
    exit 1
  fi
  state="$(timeout 8 adb get-state 2>/dev/null || true)"
  if [[ "$state" == device ]]; then
    boot="$(timeout 8 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$boot" == 1 ]] && timeout 8 adb shell pm path android >/dev/null 2>&1; then
      ready=true
      break
    fi
  fi
  if (( SECONDS >= next_report )); then
    echo "Waiting for emulator boot: ADB=$state"
    adb devices -l || true
    tail -n 5 "$log" || true
    next_report=$((SECONDS + 30))
  fi
  sleep 3
done
if [[ "$ready" != true ]]; then
  echo "::error::Emulator did not register and finish boot within 600 seconds."
  exit 1
fi
echo "Android emulator boot and package manager readiness verified."
adb shell input keyevent 82
adb logcat -c
adb shell wm size 1080x2160
adb shell wm density 420
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# Instrumentation was compiled in the preceding CI step. Install the exact tested APKs
# and run the two test classes explicitly. Keep the target app installed until screenshots
# have been retrieved (Gradle connected tests may uninstall it).
cd platforms/android
mapfile -t apps < <(find app/build/outputs/apk/github/debug -type f -name '*.apk')
mapfile -t tests < <(find app/build/outputs/apk/androidTest/github/debug -type f -name '*.apk')
[[ "${#apps[@]}" -eq 1 && "${#tests[@]}" -eq 1 ]]
adb install -r -g "${apps[0]}"
adb install -r -g "${tests[0]}"
adb shell pm list instrumentation | tee "$evidence/instrumentation-list.txt"
runner="$(sed -n 's/^instrumentation:\([^ ]*\) (target=com\.admknight\.veylroute)\r*$/\1/p' "$evidence/instrumentation-list.txt")"
[[ "$runner" == com.admknight.veylroute.test/androidx.test.runner.AndroidJUnitRunner ]]
timeout 900 adb shell am instrument -w -r -e class \
  'com.admknight.veylroute.DashboardRenderingTest,com.admknight.veylroute.ScreenNavigationTest' "$runner" \
  | tee "$evidence/instrumentation-results.txt"
python3 - "$evidence/instrumentation-results.txt" <<'PY'
import pathlib, re, sys
log=pathlib.Path(sys.argv[1]).read_text()
codes=re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$',log,re.M)
assert codes.count('0') == 2 and not any(int(c)<0 for c in codes), log
assert re.search(r'\bOK \(2 tests\)',log), log
assert re.search(r'^INSTRUMENTATION_CODE: -1\s*$',log,re.M), log
for name in ('DashboardRenderingTest','ScreenNavigationTest'):
    assert 'INSTRUMENTATION_STATUS: class=com.admknight.veylroute.'+name in log, name
print('Both required Android UI regression tests passed.')
PY
for f in dashboard-connected.png dashboard-details.png locations-map.png; do
  adb exec-out run-as com.admknight.veylroute cat "files/$f" > "$evidence/$f"
  python3 -c 'import sys; from pathlib import Path; p=Path(sys.argv[1]); assert p.read_bytes().startswith(b"\x89PNG\r\n\x1a\n") and p.stat().st_size > 1000' "$evidence/$f"
done
adb shell wm size reset
adb shell wm density reset
