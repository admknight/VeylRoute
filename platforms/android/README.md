# VeylRoute Nexus — Android

**Current public release:** see [Android releases](https://github.com/admknight/VeylRouteNexus/releases?q=android-v&expanded=true) · Android 10+ · ARM64, ARMv7, x86-64 and universal APKs, same permanent signer.

**New in 1.1:** redesigned Home, Locations, Privacy and Settings; connection timeline; draggable world map; Connection Assist (fresh bridges from the Tor Project); bridge import from a QR image; home-screen widget; short onboarding.

[![Android releases](https://img.shields.io/badge/download-Android%20APKs-3DDC84.svg)](https://github.com/admknight/VeylRouteNexus/releases?q=android-v&expanded=true)
[![Android builds](https://github.com/admknight/VeylRouteNexus/actions/workflows/android-foundation.yml/badge.svg?branch=develop%2Fandroid)](https://github.com/admknight/VeylRouteNexus/actions/workflows/android-foundation.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-43A7FF.svg)](../../LICENSE)

## Downloads

[Signed APK](https://github.com/admknight/VeylRouteNexus/releases/download/android-v1.0.0/VeylRoute-Nexus-Android-1.0.0.apk) · [Release notes](https://github.com/admknight/VeylRouteNexus/releases/tag/android-v1.0.0) · [SHA-256 checksum](https://github.com/admknight/VeylRouteNexus/releases/download/android-v1.0.0/SHA256SUMS-Android.txt) · [Signing identity](https://github.com/admknight/VeylRouteNexus/releases/download/android-v1.0.0/ANDROID-IDENTITY.json) · [Exact release source](https://github.com/admknight/VeylRouteNexus/tree/android-v1.0.0/platforms/android).

| Item | Value |
| --- | --- |
| Application ID | `com.admknight.veylroute` |
| Version / build | 1.0.0 / 10018 |
| Minimum Android | 10 (API 29) |
| Supported ABIs | arm64-v8a, armeabi-v7a, x86_64 |
| APK size | 130,734,920 bytes |
| SHA-256 | `b17f08e70aef8985c1619e351532fc97114714ed99e0cc0f24bfaaff04d9599a` |
| Production certificate SHA-256 | `163d97dfcad8290710547d8e854c0fec4e976d0c6a538212a03f88720956e424` |

The [release workflow](https://github.com/admknight/VeylRouteNexus/actions/runs/46353801623) successfully compiled both debug variants, ran unit tests, built the non-debuggable public package, verified bundled native libraries and manifest, signed with the permanent production key, independently verified the APK certificate and published all three assets. The release is public, not a prerelease. Google Play distribution is separate and has not been published.

> [!IMPORTANT]
> Public availability and successful CI do not establish privacy or anonymity. Device connectivity, DNS/IPv6 containment, restricted-network reachability, recovery, signed-upgrade behavior and complete transitive/native notice verification remain outstanding. Do not rely on this app for sensitive activity. Tor does not carry arbitrary UDP, excluded apps and engine transport use normal connectivity, and a normal browser is not equivalent to Tor Browser.

## Features

The app implements the native Kotlin/Compose Material 3 interface and original VeylRoute identity, Tor Android 0.4.9.17.1, HevSocks5Tunnel 2.20.0 and IPtProxy 5.9.0 (all three pinned by SHA-256). The implementation includes:

- Home, Locations, Privacy and Settings navigation; light, dark and Material You appearance, About, Quick Settings tile and session notification.
- System-wide or selected-app routing; explicit app bypass; fixed, pooled or random selected-country exits.
- Automatic bridge selection, private obfs4 and WebTunnel, and bundled public Snowflake configuration; no silent fallback to direct Tor when bridge mode fails.
- Circuit changes, optional circuit scheduling, Tor exit checks, disconnected relay availability checks, diagnostic logs and bounded native-engine recovery.
- Mapped DNS or optional Tor-routed DoH; mapped-DNS exact-host HTTPS exceptions with explicit limitations; encrypted private bridge storage, connection profiles and portable settings.
- GitHub APK update verification using exact Android release tags, checksums, version ordering, matching signer and explicit Android installation consent. Google Play flavor uses its own distribution channel.

These are implemented features, not independent runtime qualification claims. See [feature baseline](V1-FEATURE-BASELINE.md) and [device acceptance](DEVICE-ACCEPTANCE.md).

## Installation and first run

1. Download the APK and verify its SHA-256 against the published checksum.
2. Open the APK using Android's package installer. Allow installation from the selected source if prompted. If replacing an older, differently signed build, back up settings before uninstalling it.
3. Open VeylRoute Nexus, review the first-run guide and select the connection method. Android will request VPN permission.
4. Review routing and bypass settings, connect, then inspect connection status and diagnostics. Stop explicitly to disconnect; do not infer anonymity from a connected indicator.
5. Use Settings → Versions & updates for verified GitHub updates while disconnected.

## Build and automated releases

The active Android source is on [develop/android](https://github.com/admknight/VeylRouteNexus/tree/develop/android). Build with JDK 17, SDK 37.2 and Gradle 9.6.1.

```sh
python3 platforms/android/tools/fetch_engines.py
cd platforms/android
gradle :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest :app:assembleGithubDebug :app:assemblePlayDebug
```

Owner-authorized `[android release]` pushes on `develop/android` automatically compile, sign, verify and publish an Android release. Change `version.properties` to a higher semantic version and advance the version code by at least three for the next debug/qualification/public sequence. Routine `[android build]` pushes retain the encrypted qualification path. Existing release tags/assets cannot be overwritten. See [signing and migration](SIGNING.md) for the two-secret workflow and production certificate checks.

Original project code is MIT-licensed; native dependencies retain their own licenses. See [available bundled notices](licenses/) and the historical dependency evidence below. Maintained by [Adam Knight (@admknight)](https://github.com/admknight).



## Unified branding and repository migration

VeylRoute Nexus is the product name across Android, Windows, Linux and future platforms. The intended GitHub repository name is `VeylRouteNexus` (under `admknight`); repository ID `1463968322` remains unchanged. CI publication authorizes this permanent repository ID instead of its mutable name. The next Android build resolves the official repository using that ID, accepts only its old/new exact release URL paths and retains APK hash, package, signer and version checks. Existing Android 1.0.0 binaries are unchanged; after renaming, install a newer verified APK manually if the old updater cannot follow the repository redirect. Never recreate the old repository name while installations still depend on it. Android's package ID, production certificate and release tags are unchanged. Existing desktop binaries retain historical branding until separately rebuilt and released.

<details>
<summary>Historical development checkpoints and dependency evidence (not current release instructions)</summary>

## Historical development target

**Public distribution is authorized; independent device privacy qualification remains outstanding.** The existing Android 0.1 foundation is the baseline. No intermediate public version is planned. Windows and Linux remain locked.

The native Kotlin/Compose architecture and GitHub/Play distribution split are informed by ScopeGrid. Original VeylRoute logo and public Adam Knight identity are retained.

## Candidate implementation

- Pinned upstream Tor Android 0.4.9.17.1 and HevSocks5Tunnel 2.19.3 AARs. Download script checks SHA-256 values published by upstream. No third-party source code or signing credentials are copied into the app.
- Android VPN consent, foreground service, dual-stack default routes, mapped DNS, private Tor configuration and native TUN-to-SOCKS forwarding, with a test-only status. The engine app UID is excluded to let Tor establish its own connections; explicitly chosen bypass apps also use direct networking.
- Tor circuit/bootstrap/loopback checks and authenticated private-socket NEWNYM through the upstream controller. Selected country codes validated; country database must exist.
- Captured traffic is intended to remain blocked while the TUN exists and Tor/native forwarding is unavailable. This is not proven on devices and does not cover Android process death, user revocation, excluded apps, or OS behavior. Arbitrary UDP is unsupported by Tor. IPv6, DNS mapping, private DNS, and all failure paths require runtime tests.
- Explicit test-use warning, disconnect warning, persisted exit choices and launcher-visible app bypass selections. No protection claims based on native worker status.

## Build

```sh
python3 platforms/android/tools/fetch_engines.py
cd platforms/android
gradle :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest :app:assembleGithubDebug :app:assemblePlayDebug
```

Minimum supported device OS for this candidate is Android 10 (API 29), as required by the pinned HevSocks5Tunnel 2.19.3 AAR. Android 8 and 9 are not supported by this integration; no manifest override is used.

Uses the established JDK 17, SDK 37.2, Gradle 9.6.1, AGP 9.5.1 and Kotlin/Compose configuration. GitHub Actions builds debug artifacts, checks native libraries for three ABIs, and generates SHA-256 sums. Release build variants are intentionally disabled. Do not distribute development APKs as v1.0.0.

## Dependency evidence

- Tor Android: https://github.com/guardianproject/tor-android ; BSD-3-Clause, additional bundled-library notices apply.
- Published Tor AAR metadata: https://github.com/guardianproject/gpmaven/tree/master/info/guardianproject/tor-android/0.4.9.17.1
- HevSocks5Tunnel: https://github.com/heiher/hev-socks5-tunnel/releases/tag/2.19.3 ; MIT, bundled-library notices apply.
- Before release: verify complete transitive/native license notices, source provenance and security updates; verify device ABI compatibility and native integrity. The pinned digests protect against changes to the downloaded files, not against an untrusted publisher.

## Device feedback: development build 10000

A physical-device test demonstrated installation and seven-page navigation, but reported a Tor configuration failure at 0% with US exit selection and unreadable dark-theme labels. Build 10001 changes resource lookup to direct Tor library resource IDs, verifies atomic database/config writes, preserves the actual startup failure stage and adds copyable diagnostics. Root cause of the device exception is not yet proven; no connected state or leak qualification is claimed. Dark surface content color, system-bar insets, searchable country multi-selection and app filtering address the observed interface deficiencies. Captured traffic remains blocked after a fatal startup error until the user explicitly stops the VPN.

## Build 10002: restore original product functions

The 10001 CI failure was an unresolved R.raw reference because the AAR does not expose the expected GeoIP resource symbols. The replacement downloads the upstream country databases at Guardian Project tor-android revision 2a19e4e8ac21c6f59d6c2efc503b000967932602, checks exact size and Git blob identity, records SHA-256 in CI, packages as app assets, and verifies the APK bytes. This is candidate provenance; independently pinned SHA-256 and full GeoIP notices remain release gates.

The new branch implements explicit system-wide bypass and selected-app-only capture, with separate saved lists and no empty allow-list fallback. Private obfs4 mode includes a multiline editor, strict format validation, official retrieval links, Keystore-encrypted saved lines, and candidate IPtProxy 5.9.0 integration (MIT; upstream tag b7f48914e10de6a198510e843e1a7d8f56f658e5). Source and Maven Central coordinate reviewed; independent digest and transitive/native notice verification outstanding. No bridge details are emitted by app diagnostic messages; Tor still needs an app-private plaintext runtime torrc, removed on normal cleanup; crash cleanup and upstream log redaction require runtime qualification. No silent direct fallback is allowed when bridge startup fails. All changes are development-only, not a proven connection or safe leak protection.

See [Android v1.0 feature baseline](V1-FEATURE-BASELINE.md) for the parity and acceptance contract.

## Build 10003 — consolidated device-test candidate

Build 10002 passed both debug variants, unit tests, three-ABI Tor/TUN/IPtProxy checks and GeoIP asset identity checks (run 46314721307). Build 10003 incorporates private WebTunnel, Snowflake using public upstream Orbot data pinned at 0066a76c2e71e8c3707aab7d4805d9215a7c6a6e (BSD-3-Clause notices retained), automatic bridge pool without direct fallback, preflight, Tor-only SOCKS exit check, before/after NEWNYM reporting, random exit selection, user-initiated disconnected Onionoo relay metadata, app icons, consolidated navigation, first-run guide, component inventory and GitHub-only Android stable metadata check. No direct HTTP/DNS fallback is used by the SOCKS exit probe. Metadata checks explicitly use ordinary connectivity while disconnected. Circuit interruption recovery is limited to restoring forwarding when Tor reports ready; no process-death or full automated restart guarantee.

Remaining functional limitations are explicit: custom system DNS providers and website-level bypass are not safely supported by the current mapped DNS/TUN engine; Android Always-on/lockdown and automatic restart across crashes remain unqualified. Installer/update application and component replacement are withheld until signing and integrity validation. The public Snowflake bootstrap data may become stale and does not prove reachability. CI and physical device retesting required. Build concurrency cancels superseded runs on the same ref.

## Build 10004 — network policy, lifecycle and signed update candidate

Adds opt-in Cloudflare, Google and Quad9 DNS-over-HTTPS through an authenticated session-local SOCKS boundary, with only virtual DNS UDP/TCP supported and other UDP denied. Mapped DNS is retained as the default. A separate opt-in mapped-DNS exact-host HTTPS exception policy resolves only explicitly approved names directly, only to public IPv4 on port 443; no IP-wide/CDN rule or URL-level isolation. The policies are mutually exclusive to prevent claiming hostname visibility for real-IP DNS. All new paths require device/packet-trace qualification; user-selected exceptions are intentionally direct. Android Always-on launch, optional sticky service restart and refusal of direct exceptions in lockdown are candidate implementations, not a process-death guarantee. GitHub stable update staging requires exact Android GitHub asset name, API digest, matching checksum manifest, package ID, strictly newer version code, version name and identical signer, inactive session and explicit Android installer consent. Google Play remains store-managed. Native components update with the verified whole APK, not independent runtime binaries. Release variants remain disabled until production signing, upstream notices and actual runtime qualification. No release signing key was created or exposed. See the device acceptance plan.

## Remaining v1.0.0 gates

1. Compile and test the development integration; verify device installation, foreground service consent and native startup, cancellation, repeated connect/disconnect, and Tor control. Unit tests do not verify traffic.
2. Complete obfs4 transport and encrypted bridge storage, proper exit-country enforcement and bridge validation.
3. Qualify real traffic and DNS/IPv6 leak prevention; packet capture across startup, failure, network switches, background restrictions, revocation, process death, and recovery. Verify OS Always-on/lockdown and bypass semantics before advertising kill-switch guarantees. Verify that no traffic is routed directly except explicit bypass and necessary Tor transport. Test Tor UDP limitations and DNS mapping behavior.
4. Complete authenticated GitHub/Play update channels, signature continuity, hash checks, active-VPN update blocking and rollback/upgrade evidence.
5. Complete device/emulator and security qualification, signing configuration, upstream/license notices and release review. Only then enable and publish a signed 1.0.0. No intermediate public releases.

No public release or stable protection claim is authorized by development CI alone.

## Independent Android branch and signing continuity

`develop/android` is the active independent Android branch. Existing Windows/Linux and historical Android branches are preserved. The previous persistent development signer has been retired. Production qualification uses the protected automatic qualification signing workflow described in SIGNING.md. See [signing and migration](SIGNING.md). Production release and Play App Signing remain separate qualification gates.

## Production signing revision

The retired development signer is no longer used. Explicit -PandroidQualificationCandidate=true builds an unsigned non-debuggable GitHub qualification APK without setting QUALIFIED_RELEASE. The automatic trusted-branch signing job verifies the permanent production certificate and encrypts the test bundle before artifact upload. See [SIGNING.md](SIGNING.md). Stable publication remains blocked by device and security acceptance.


## RC2 source-only checkpoint

Adaptive Material 3/Material You appearance, native navigation, profiles, portable settings, Quick Settings, custom DoH, circuit scheduling, network observation and bounded sequential bridge switching are staged for qualification. Candidate 1.0.0-rc.2 / build 10011; no APK or build was authorized for this source-only push. On develop/android automatic push builds are disabled; manual workflow dispatch remains available only when authorized. Fatal native engine restart, Android compilation and device/privacy qualification remain outstanding. See V1-FEATURE-BASELINE.md and DEVICE-ACCEPTANCE.md. No desktop changes or production release.


## Native engine recovery and connection notification (source-only)

The VPN owner retains its original TUN descriptor and immutable session settings. Tor, IPtProxy and Hev run in the same private, non-exported :native_engine process; only the engine process receives duplicated tunnel FDs. IPC uses explicit commands, owner Binder identity, same UID, a dedicated control looper and bounded worker calls. Native failures retire that process. The supervisor never starts a replacement until the old binding is released and Binder death confirms that the previous process and its native forwarding worker cannot continue. The three permitted recovery attempts use 1/3/9-second backoff, wait while the underlying network is absent, respect the automatic recovery preference/Always-on, and never fall back to direct Tor for bridge sessions. If retirement cannot be confirmed, no replacement starts; the app reports uncertainty rather than asserting protection. A complete VPN-owner process death is not covered by engine isolation; Android lockdown remains necessary for OS-enforced containment.

The low-importance ongoing connection notification provides app launch, Disconnect during an active session, and New circuit only when Tor and forwarding report ready. New circuit uses the existing rate-limited command and does not promise a changed IP or closure of existing streams. Recovery and disconnect states are shown; the notification is removed on confirmed disconnect/service end. Android 13+ asks for notification permission on first connection; denial does not prevent VPN consent, but the drawer controls may be unavailable according to Android settings. No claim of privacy or device performance is implied by native readiness or a Tor-only exit check.

Verification: source-level candidate only. The pure recovery supervisor was exercised locally (11 checks, including bounded retries, retirement/forwarding proof and offline waiting). Actual Android IPC, manifest merging, native crashes/hangs, descriptor ownership, notification action delivery, cancellation and packet-level containment require Android qualification. No Android build or release initiated.


## Owner-authorized compilation checkpoint

The `develop/android` workflow accepts push-triggered compilation only for commits explicitly marked `[android build]`. Ordinary Android pushes skip the build job. This owner-authorized compilation checks both debug variants and the non-debuggable unsigned candidate, including the packaged private native-engine process, service export/permission boundaries and notification permission. No public release, production signing, or device qualification is authorized by a push build. The recovery implementation is source-complete for this checkpoint; runtime fault injection and packet containment still need qualification.


## RC3 native user experience enhancements

Owner-approved additions: adaptive connection/recovery ring respecting system animation settings, optional standard in-app touch feedback, adaptive launcher icon retaining the original color mark and using the existing power symbol as Android 13+ monochrome artwork, local sampled tunnel upload/download counts, offline setup-guide privacy tips, and offline VeylRoute Nexus artwork unlocked with seven timely taps on About's version card. Nexus displays fictional nodes and Adam Knight credits, without reading or changing the connection. Counters remain in memory for one session and may undercount bytes lost between samples or restarts. No extra permissions, dependencies, network calls or production-signing changes. Candidate 1.0.0-rc.3 (10013), debug build 10012; stable reserved at 10014 or higher. Device behavior remains unqualified.


## User-facing version policy

Use conventional major.minor.patch versions, beginning with 1.0.0, in the Android package and normal interface. Test status remains a separate disclosure, not a suffix to the version name. Internal version codes must increase across successive installable builds: current debug 10014, qualification 10015, reserved stable 10016 or higher. Debug and qualification APK filenames explicitly identify their status. The public stable tag/asset convention and existing checksum, version-code, signer, consent and qualification gates remain unchanged. This naming change does not qualify or publish the app.


## Nexus release integration (current policy)

Android display branding is VeylRoute Nexus; package, logo, public identity and routing architecture are unchanged. All builds report 1.0.0. Debug 10016, non-debuggable qualification 10017, stable reserved 10018 or higher. Stable tag: `android-v1.0.0`; exact GitHub APK name: `VeylRoute-Nexus-Android-1.0.0.apk`; checksum manifest: `SHA256SUMS-Android.txt`. The updater rejects debug/qualification assets and retains existing signer, version and digest checks. The two-secret protected automatic signing procedure in SIGNING.md supersedes older manual-dispatch, secret and bundle-passphrase instructions. Successful owner-authorized `[android build]` pushes on `develop/android` automatically start qualification signing; manual dispatch remains optional. Existing environment rules apply; public release and device acceptance remain separate gates. Compilation, production signing, independent owner certificate comparison and device acceptance must be confirmed; no public release is implied by this integration.


## Current public distribution policy (supersedes historical publication holds)

Owner authorizes immediate public Android distribution and automatic publication for intended releases. Push a commit on `develop/android` with `[android release]` to run the complete build, signing, independent signature verification and GitHub publication pipeline. Routine `[android build]` pushes retain the encrypted qualification artifact. Update `platforms/android/version.properties` before each new release; use a higher semantic version and version code (advance code by at least three for the next debug, qualification and public builds). Public 1.0.0 uses code 10018. Public release uses the permanent production signer SHA-256 `163d97dfcad8290710547d8e854c0fec4e976d0c6a538212a03f88720956e424`; two existing signing secrets are unchanged. Existing releases and tags must not be overwritten; Android does not replace the Windows latest-release designation. No manual dispatch or additional approval is required by the workflow. Independent device/privacy, upgrade and native/transitive notice qualification remain outstanding until verified; public availability does not establish those claims. In-app and release-note warnings remain explicit. No unrelated desktop or Play publishing changes.

</details>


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


## Android 1.0.2 map and connection presentation candidate

Adds an offline Natural Earth 1:110m world map on Locations. The map and country list share selection, freshness and active-session rules; select one or multiple countries, save, then connect. Availability is only the existing user-requested Tor relay snapshot. The map shows configured country preferences, not a verified IP position, device position or circuit path. Small territories remain selectable through the full ISO list. No map network service, GPS permission, tracking, external map SDK or key is added. See licenses/NaturalEarth-MAP-DATA-LICENSE.txt.

Connection presentation: publish Tor/tunnel readiness on forwarding transitions instead of overwriting the exit result during every health poll; clear the displayed IP for pending/failed/non-Tor checks and preserve before/after comparison only for verified results. A rejected New Circuit request alone is not presented as a confirmed traffic block. UDP, DNS, fail-closed recovery, native engines, application ID, ABI packages, signer and saved settings are unchanged. Browser-specific transient errors and network-change recovery still require physical device reproduction and testing; Tor SOCKS checks do not establish browser routing or leak freedom. The 1.0.2 candidate requires CI and device review; 1.0.1 remains the public baseline until a newer release is published.

## 1.0.2 UDP compatibility and update workflow

Upgrade the pinned HevSocks5Tunnel dependency from 2.19.3 to stable 2.20.0 (upstream tag commit 75dbc1e9ace6c70d3d1b94df7c283efe1de7effc; AAR SHA-256 ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9). Upstream fixes include mapped DNS query validation, UDP PCB matching, session termination, session-count churn and task-creation deadlock. TProxyService.java is unchanged (Git blob 13432eff79dc9068619bef28455e1ce4f08ad025). No unsupported UDP direct fallback or attempt to forward QUIC through Tor is added. The DNS-over-HTTPS SOCKS proxy has independent TCP and UDP admission limits; idle associations that never submit a valid virtual-DNS query expire. UDP mode is still standard UDP ASSOCIATE, not the proprietary UDP-in-TCP mode; mapped DNS remains native. This does not establish a guaranteed automatic QUIC fallback or prove the original intermittent browser failure resolved.

Updater follows ScopeGrid's user experience (reference behavior only, no copied implementation): check on opening Updates while disconnected, optional foreground version notices with Later/Skip, actual APK download progress, current/available version and release notes, verified-cache reuse and one download-and-install action. Retain existing exact repository, release, manifest, digest, signer, package/version, ABI and Android installer confirmation checks; also verify expected file length. No automatic direct checks during active VPN; Play builds remain store-managed. All native/ABI and emulator gates apply; physical device testing remains outstanding.

### 1.0.2 publication

Qualification build and production-signed candidate passed in Actions run 46463169101 (source commit 81cbcb4161fed2f404b29d5215e1994b7bc5e00a). Trigger the separate public distribution workflow with all four APK variants and existing integrity, emulator and signing gates. Device connectivity, privacy and signed in-place upgrades are not independently qualified; publication remains contingent on the release workflow succeeding.
