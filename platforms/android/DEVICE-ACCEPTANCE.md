# Android v1.0.0 device acceptance — build 10004

Development APK only. Do not rely on it for privacy before independent verification. Install only the GitHub variant for controlled testing, stop any active VPN before replacing it, and report build number. Use the non-debuggable production-signed qualification candidate once provisioned. Earlier runner-generated debug APKs may have incompatible certificates; do not uninstall until necessary settings have been preserved. The transition to a new signing identity may require a one-time clean install. Subsequent same-signer upgrades must preserve settings. Do not share private bridge lines.

Record result and device OS for each check:
1. Install, setup guide, readable UI, permissions, app/exit selection; cancel at startup and restore ordinary connectivity.
2. Direct Tor where available, private obfs4, WebTunnel, Snowflake and automatic bridge mode on the target network. Verify no silent direct fallback when all bridges fail.
3. System-wide without exceptions, system-wide with intentional app bypass, selected apps only. Confirm captured and uncaptured paths separately.
4. Exit IP through SOCKS, country selection, New Circuit before/after. A repeated IP is not automatically a failure.
5. Default mapped DNS; each DoH mode separately; verify actual DNS packets and resolver behavior with controlled test names and packet capture on Wi-Fi/mobile. No independent leak-free claim based on app checks. Verify IPv6 and non-DNS UDP containment.
6. Explicit exact-host HTTPS bypass only, unmatched hosts and IP-only requests through Tor; confirm intended direct traffic and no unintended direct traffic. Test clearing exceptions and incompatibility with DoH. Do not infer URL/path isolation.
7. Switch Wi-Fi/mobile, background/screen-off, Tor interruption, cancel/reconnect, Android process death, permission revoke and reboot. Test optional Android Always-on and lockdown on system-wide with no exceptions; verify actual blocked traffic across failures. Observe OS-specific limitations.
8. Check GitHub update detection and Play separation. For installer/upgrade qualification use separately signed controlled release fixtures; verify wrong hash, wrong package/signer, old version and active VPN all rejected. Verify settings retained on valid same-signer upgrade. No private signing material in source.
9. Production publication requires all applicable acceptance evidence, upstream license/provenance, a securely provisioned persistent signing key and a signed Android-only release; no debug APK as stable.

CI is source/compile/unit/packaging evidence only. Device screenshots of connected state do not establish leak freedom.


## Modernization acceptance additions (not executed)

- Verify four-tab navigation, all secondary pages, back behavior, small screens, rotation, font scaling, TalkBack, dark/light/system appearance, activity log and first-run guidance on API 29 and current Android.
- Save, apply and delete encrypted local profiles; verify key-loss handling, no secret output, atomic saved policy and no changes while VPN active. Export portable settings and inspect bytes; import invalid/oversize/tampered/unsupported files; require an explicit confirmation and unchanged saved policy on rejection. Verify private bridge material is omitted.
- Compare real transport bootstrap on Wi-Fi/mobile, explicit obfs4/WebTunnel/Snowflake and automatic last-success selection. Simulate individual listener failures and complete connection failures. Verify full bounded sequential failover, no implicit direct fallback, fatal engine restart and no uncaptured routing during retries.
- Validate fresh/stale/unknown availability, random selection and actual exit policy. Do not infer exit geography from country preferences alone.
- Verify scheduled and manual NEWNYM behavior while ready, pause/resume when blocked, rate limits, no new-IP promise and no existing stream closure assumption.
- Verify custom DoH through Tor, TLS hostname validation, resolver behavior, DNS/IPv6/TCP/UDP capture, exact-host exception boundaries, app include/exclude modes, native failures and network switching with independent packet traces. Exercise system lockdown and process death.
- Verify Quick Settings tile, confirmation flow, notification actions, battery restrictions, recovery, permission revocation and restart.
- Check production-signed non-debuggable APK identity, cert, versions, ARM/native dependencies, secure delivery, in-place signed upgrade, preserved settings, channel-specific update verification, no embedded secrets, complete native/data notices and performance.
- Device and production acceptance cannot be replaced by host tests or syntax parsing. The owner authorized this source-only checkpoint push without running a build. Obtain explicit approval before building or publishing; never publish an unqualified app.

### Adaptive and Material You acceptance

- Test actual window widths 320, 360, 412, 600, 840, 1200 dp in portrait/landscape and split-screen, with normal and enlarged text (1.3x, 1.5x, 2x), display-size changes, keyboard and system-bar insets. Check for clipping, horizontal scroll, overlap, missing actions, accessible targets and natural scroll behavior. Device window changes must not silently change connection policy or interrupt service.
- Verify navigation bar/rail transitions, Back, page state, country and app lists, profile and bridge editors, modal dialogs, and touch and TalkBack navigation. Actual screen rendering has not been tested.
- Verify Material 3 system/dark/light choice, persisted wallpaper-color opt-in on API 31+, branded fallback on API 29-30, correct surface/container/foreground roles, legible system bars, Android contrast settings and runtime theme changes. Contrast checks cover only the explicitly tested static brand pairs, not all rendered states or dynamic palettes. Appearance must not alter routing, saved private bridge data or security state.
- Observe a novice user independently complete first connection, location selection, disconnect, understand a blocked connection, find alternative methods and read a clear privacy explanation. Advanced controls remain discoverable but do not obstruct a basic connection. No novice usability claim before observed completion.



## Native-process and notification acceptance (mandatory)

- Verify the VPN service stays in the main app process; TorService, NativeEngineHost, IPtProxy and Hev execute in :native_engine. Confirm only the app can bind the engine host. Verify the original TUN remains open while the host is killed; duplicate FD is reclaimed on host death.
- Induce controlled engine-process death, Tor runtime error, hung control command, unexpected tunnel-worker exit, service disconnect/binding failure and startup timeout in a test environment. Capture packets during every failure and recovery. Confirm old Binder death before each new start, no overlapping engine generations, no unapproved direct path, immutable session bridge/exit/app/DNS settings, bounded attempts, offline waiting, user stop/revoke cancellation, no stale probe results, and no restart when automatic recovery is disabled unless Android Always-on requires it.
- Test an unconfirmed retirement: no replacement, explicit uncertainty in UI and notification, user can retry disconnect or revoke via Android settings. Separately test VPN-owner process death under Android Always-on and lockdown. The engine process isolation does not prove whole-device fail-closed behavior.
- Exercise notification permission allow/deny on Android 13+, older Android, display/lock-screen settings, connecting/progress, Tor ready, confirmed exit, interruption/retry and stopping. Tap Disconnect while connecting, ready and recovering; verify native process termination and notification removal on disconnect. Tap New circuit only when ready; verify existing rate limiter, stale-action no-op when disconnected, no new session or direct fallback, and status/action removal during interruption. Confirm repeated status refreshes are quiet.
- Verify no private bridge lines or credentials are emitted by recovery diagnostics, that runtime config files are removed after confirmed retirement, and that retained Tor data remains readable across controlled process restarts.

These are target-device acceptance cases, not tests already executed.


## RC3 experience acceptance

- Check adaptive connection animation, system reduced motion, optional haptic feedback, original color icon and Android 13+ themed launcher icon.
- Verify sampled tunnel bytes during traffic, recovery, counter resets and disconnect, without collecting off-tunnel traffic.
- Verify privacy tips, seven consecutive taps on About version card, pause reset, offline Nexus interaction and closing without changing VPN state.
- Run ExperiencePolicyTest and existing native recovery, ABI and manifest checks. These are acceptance requirements, not executed device tests.


## Version presentation acceptance

Verify Android package versionName and the header, About and Updates screens show 1.0.0 without an RC suffix or internal build code. Test status remains visible for unqualified builds; seven-tap Nexus unlock remains available on the version card. Confirm candidate/stable upgrade ordering and existing verified-update gates. No public release is implied by a plain version name.


## Nexus qualification update

Use current build 10017, versionName 1.0.0, VeylRoute Nexus launcher, dashboard, About, notification and tile labels. Confirm exact stable asset discovery and rejection of debug and qualification assets. Follow SIGNING.md for the current two-secret owner verification procedure. Earlier build numbers above are historical. All previous device, routing, failure and privacy acceptance requirements remain mandatory.


## Current public distribution policy (supersedes historical publication holds)

Owner authorizes immediate public Android distribution and automatic publication for intended releases. Push a commit on `develop/android` with `[android release]` to run the complete build, signing, independent signature verification and GitHub publication pipeline. Routine `[android build]` pushes retain the encrypted qualification artifact. Update `platforms/android/version.properties` before each new release; use a higher semantic version and version code (advance code by at least three for the next debug, qualification and public builds). Public 1.0.0 uses code 10018. Public release uses the permanent production signer SHA-256 `163d97dfcad8290710547d8e854c0fec4e976d0c6a538212a03f88720956e424`; two existing signing secrets are unchanged. Existing releases and tags must not be overwritten; Android does not replace the Windows latest-release designation. No manual dispatch or additional approval is required by the workflow. Independent device/privacy, upgrade and native/transitive notice qualification remain outstanding until verified; public availability does not establish those claims. In-app and release-note warnings remain explicit. No unrelated desktop or Play publishing changes.


## Android 1.0.1 corrective release and distribution

Version 1.0.1 (public build 10021) is the next intended Android release. The existing 1.0.0 remains the published baseline until the automatic release workflow succeeds. The new package keeps the existing application ID and production certificate, with no settings reset. All four APKs are complete standalone installers, not Android split-package components.

| Device | Asset suffix |
| --- | --- |
| Modern ARM phones | `-arm64-v8a.apk` |
| 32-bit ARM devices | `-armeabi-v7a.apk` |
| Compatible Intel devices/emulators | `-x86_64.apk` |
| Fallback / v1.0.0 updater | `.apk` (no ABI suffix) |

Every release asset uses the prefix `VeylRoute-Nexus-Android-<version>`. The in-app updater chooses the first available compatible device ABI in Android's preference order, then the universal APK. All APKs are independently checked for exact package, version, native libraries, checksum and permanent signer. The new updater also checks archive architecture. A shared checksum manifest and identity JSON describe all four signed assets and their measured byte sizes. No old release is overwritten.

1.0.1 corrects compact dashboard stacking, back navigation, responsive action rows and dialogs, spacing, selection controls and update feedback. Native libraries are compressed and code/resource shrinking uses conservative application and JNI keep rules. Android emulator rendering and navigation regressions must pass before release; physical-device privacy, connectivity, actual ARM runtime, accessibility coverage and signed upgrades still require independent testing. See the workflow UI evidence artifact for screenshots and test reports. The GitHub release page provides the actual publication status and download sizes.


## Android 1.0.2 map and readiness regression

- Verify offline world map loads without contacting an external service, using location permissions or changing connection settings. Verify selection/remove on the map and country list, save/automatic/random pool, stale/unknown/zero/fresh relay data, disabled edits during active VPN, zoom/reset, narrow screens and light/dark themes. The map must never imply actual exit geography or circuit path. Verify the full ISO list remains available for small territories and TalkBack.
- Reproduce cold start, repeated connect/disconnect, Chrome with QUIC Default, reconnect, explicit Tor exit recheck (success/failure/not Tor), and NEWNYM. Require no stale exit display or periodic overwriting of a successful/failed probe result. Record separate browser HTTPS/Tor-check results, physical network changes, packet traces and DNS/IPv6 tests. Do not alter unsupported-UDP containment or network transition fail-closed policy without reproducible evidence. The map emulator test is a UI test, not a device connectivity or privacy test.

## 1.0.2 UDP and update acceptance

- Compare 2.19.3 versus 2.20.0 on the same device and network with Chrome QUIC Default, cold/repeated connect, HTTP/3-advertising and TCP-only HTTPS endpoints, mapped DNS and each DoH mode; record timings and errors. Capture physical-interface packets and verify no captured non-DNS UDP escapes, including IPv6 and UDP/443. Tor does not relay arbitrary UDP; browser TCP fallback is application-dependent. Check Wi-Fi/mobile changes and native process retirement. Loopback proxy regression checks quota isolation and unsupported UDP refusal but does not verify packet-level rejection or real browser fallback.
- Verify update-page entry, direct-check opt-in, later/skip, correct architecture and size, release notes, progress, failure/retry, cache reuse, install permission return, cancellation/declining Android confirmation, matching signer, retained settings, tamper rejection and no update requests during active sessions. Do not claim physical-device signed upgrade verified from CI alone.
