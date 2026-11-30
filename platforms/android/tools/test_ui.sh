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
# Start ADB before the emulator and pin all commands to the new device.
# A dead emulator must fail immediately with its actual log, not an opaque wait timeout.
mkdir -p platforms/android/ui-evidence
evidence="$PWD/platforms/android/ui-evidence"
emu_bin="$sdk/emulator/emulator"
# Even with -no-audio, the emulator executable links PulseAudio at load time.
# Install the runner-side runtime dependency before invoking the emulator.
if ! ldconfig -p | grep -F 'libpulse.so.0' >/dev/null; then
  sudo apt-get update -qq
  sudo apt-get install -y --no-install-recommends libpulse0
fi
ldconfig -p | grep -F 'libpulse.so.0'
qemu="$sdk/emulator/qemu/linux-x86_64/qemu-system-x86_64"
test -x "$qemu"
ldd "$qemu" | tee "$evidence/emulator-runtime-libraries.txt"
if grep -F 'not found' "$evidence/emulator-runtime-libraries.txt"; then
  echo "::error::Android emulator has unresolved runtime libraries."
  exit 1
fi
"$emu_bin" -version
"$emu_bin" -accel-check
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
