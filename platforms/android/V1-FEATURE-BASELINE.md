# VeylRoute Android v1.0.0 — product baseline

## Governing intent
A GUI-first privacy-routing control center, designed to give users control of their own connection, routes and privacy, including restricted network environments. Android is a platform-native implementation of the same product, not a reduced-feature Tor frontend. Original icon, public project identity Adam Knight, MIT original code, and existing desktop editions are preserved. One public Android v1.0.0 release after qualification; internal debug builds only until then.

## Source-backed parity and acceptance
Source references: [Windows README](../../README.md), [legacy user guide](../../docs/USER-GUIDE.txt), [privacy H3](../../docs/VEYLROUTE-GUI-PRIVACY-H3.txt), [Windows v3.0.1 release](../../docs/RELEASE-v3.0.1.md), [Linux README](../linux/README.md), current Android branch and user physical-device feedback. Earlier product requirements recovered from accessible conversations; complete transcripts were not available. Use ScopeGrid as an architectural/UI reference without copying credentials, unrelated domain code, or private identity.

| ID | Required function | Build 10004 disposition / acceptance |
| --- | --- | --- |
| VR-A01 | First run and GUI-first control, explicit VPN consent, progress, cancellable start, safe Stop | Partial; test physical device, cancel/restart/revoke |
| VR-A02 | SystemWide / SelectedAppsOnly, explicit direct bypass, separate lists | Candidate source; confirm captured and bypass apps by packet trace |
| VR-A03 | Private obfs4, paste/validate/save/get bridge help, no direct fallback | Candidate source; verify dependency integrity and device bootstrap on restricted network |
| VR-A04 | WebTunnel / Snowflake alternative connection options | Candidate source: private WebTunnel, public Snowflake, automatic bridge pool; independently qualify on device, no direct fallback |
| VR-A05 | Fixed exit, selected pool, country availability and clear unknown state | Candidate source: country pool, random single country, explicitly requested disconnected Onionoo metadata; verify actual exit behavior |
| VR-A06 | Authenticated New Circuit, rate limit, before/after exit IP | Candidate source: explicit SOCKS-only TLS check and before/after comparison; no guarantee of new IP; test on device |
| VR-A07 | DNS provider choices and DNS/IPv6 containment, independent leak verification | Candidate mapped DNS and selectable DoH via Tor; device trace and leak qualification pending |
| VR-A08 | Fail-closed captured traffic, crash/network change recovery, Android Always-on/lockdown behavior | Candidate Always-on and opt-in sticky restart; actual crash, lifecycle, cancellation, revocation, stale state and network changes unverified |
| VR-A09 | Overview health, actual connection and readiness indicators, Preflight, live status, classified copyable diagnostics | Candidate source: preflight, health page, SOCKS exit check, progress, logs; verify actual runtime state, never equate bootstrap with protection |
| VR-A10 | Native app interface, search, system bars, mobile layout, first-run help, native notifications | Candidate source: consolidated navigation, first-run guide, app icons; visually inspect on device |
| VR-A11 | Component inventory and verified maintenance, About and channel-specific update | Candidate GitHub verified APK staging/explicit installer, Play store-only, whole-APK native component updates; signing and actual upgrade/rollback qualification pending |
| VR-A12 | Website-specific bypass | Candidate exact hostname-form HTTPS exception, mapped DNS only, explicit public IPv4 resolution; no URL/path/virtual-host guarantee or IP/CDN bypass. Runtime qualification pending |
| VR-A13 | Qualification | Both variants, ARM64/ARMv7/x86-64, runtime, DNS/IPv6, bridge failure, restricted-network test, signing and provenance; all required before publication |

## Platform constraints
Tor is primarily TCP; arbitrary UDP cannot be passed through as an ordinary VPN. Android app UID capture and Always-on semantics differ from desktop WFP/nftables. Browser fingerprinting protections are not supplied. Country availability is not connection assurance. A successful APK build is not evidence of safe routing. Do not promise unrestricted access on every network. Keep Windows and Linux baselines unchanged. Use release variants only after acceptance.

## Next unresolved functional work
Prioritize proven connection and bridge path on a real device, then complete recovery, privacy verification, exit availability/health, first run, Android-appropriate update flow, and alternative transports. Keep this file aligned with actual evidence; no checkbox-only claim of completion.


# Android v1 modernization — source checkpoint, no build

Baseline: `a2aa4235979ec6dadccee2a77e27e0299383a316` on `develop/android`. Existing Windows/Linux branches and release assets are out of scope. Owner authorized this source-only push without running a build. This does not approve an APK, release or privacy qualification.

| Requirement | Local source disposition | Outstanding evidence / implementation |
|---|---|---|
| Independent native Kotlin / Compose Android edition, Android 10+ | Existing baseline retained; navigation, dashboard, preferences, profiles, tile, network watcher separated into components | Android build and target runtime |
| Home, Locations, Privacy, Settings; uncluttered dashboard | Four primary tabs, power control, elapsed time, actual reported progress/exit IP, connection summaries and diagnostics moved off Home | Adaptive shell and sized controls added; host layout rules pass. Device visual, accessibility and responsive layout checks remain; actual exit geography not independently verified |
| System/dark/light appearance | Dedicated native Material 3 theme; system/dark/light and wallpaper palette opt-in on API 31+, branded fallback and saved light/dark migration. Host preference/contrast rules pass | Android dynamic color rendering, system bars and appearance changes on device |
| Fixed, pool, random, exit availability | Existing selection retained; local fresh-count policy distinguishes zero vs unknown, six-hour freshness bound with five-minute clock tolerance | Test real Onionoo response and actual exits; profile/connection fresh snapshot enforcement not yet complete |
| Private obfs4/WebTunnel, Snowflake, explicit direct | Existing parsers, official bridge retrieval links and encrypted current bridge store retained | On-device all transports; verify upstream IPtProxy artifact and notices |
| Automatic permitted transport selection | Last observed first-hop transport preference, available listener selection, partial local start failure handling, no direct fallback | Bounded sequential bridge switching is implemented in local source and policy-tested. Live failover and bounded fatal native-engine restart remain unqualified/incomplete. |
| Separate routing modes, searchable apps and icons | Existing baseline retained, validated settings model rejects empty selected mode and own app UID rule | Device traffic capture and app rule tests; transport UID excluded |
| DNS policies and website exceptions | Existing mapped and three DoH choices; validated custom HTTPS DNS endpoint and exact-host compatibility; proxy patch prepared | Android compile, resolver response, DNS/IPv6 packet trace, exact-host bypass and authenticated proxy tests |
| Manual/optional scheduled circuit requests | Existing authenticated NEWNYM, rate limit retained; monotonic ready-only scheduling and queued exit recheck added | Device circuit request, existing streams, timing and actual IP observation |
| Recovery, fail-closed routing, Always-on/lockdown | Existing capture/lockdown controls retained; default recovery true for new preferences, physical network observation, recheck forwarding on network changes | Real network handoffs, native-stop failure, fatal engine restart, process death, revoke and lockdown tests; no promise of complete OS-wide containment |
| Profiles | Local encrypted AES-GCM records, separate saved configuration, atomic preference edit, apply and delete confirmation | Android Keystore, profile round-trip on device, rotation and state races |
| Import/export | Versioned bounded format with no private bridge field, explicit apply confirmation, validation before write | Storage Access Framework runtime, denied access, interrupted writes, cross-version migration; private bridge backup deliberately excluded |
| Quick Settings and notifications | Tile reflects reported phase and opens existing connect/stop confirmation; existing notifications retained | Tile lifecycle, permission, locked screen, Android 10–current API tests |
| Health, setup, diagnostics, battery guidance | Existing local preflight and setup help; classified timestamped log, network and transport status, battery settings link | Beginner-first welcome, simplified setup guidance and collapsible advanced connection settings added. Guided first-run UX and complete UI polishing still need device validation; independent leak-test evidence not available |
| Secure application/component updates and About | Existing distinct GitHub/Play channels and verified whole-app updater retained | Upgrade, rollback, signing continuity, distribution and full notice checks |
| Permanent production signing and release | Existing protected production-signing workflow preserved; candidate RC2 / 10011 and planned stable 10012 only in offline overlay | Owner-generated production certificate and secrets, signed production candidate, complete release acceptance and explicit user approval |

## Evidence

- Original baseline CI run 46328516077 passed debug and unsigned RC1 build and packaging. This is **not** CI for the local changes.
- Exact Git blob identity checked for copied MainActivity, VeylVpnService, BridgePolicy, RoutingPolicy and PublicBridges. MainActivity and VeylVpnService transforms executed on exact source copies. All 19 pinned repository baseline blob identities must match before this source-only update. Android compilation and actual device qualification have not run.
- Local Kotlin/JVM policy checks: 61 passed (including adaptive, theme and automatic bridge attempt checks). These cover settings serialization, private bridge exclusion, strict transport policy, timer logic, DoH validation and snapshot freshness. They do not exercise Android or native libraries.
- Kotlin PSI syntax parser checked 16 component files, two integrated source files and the new unit test source: zero parse errors. This is not Android type checking or APK validation.
- Environment: JDK/Kotlin compiler present; no Gradle, Android SDK or ADB; GitHub DNS/clone failed. Connector source reads were available, but not a local complete repository checkout.

**Release state: BLOCKED. Source-only checkpoint; no APK, no build or release authorized.**



## Native engine recovery and connection notification (source-only)

The VPN owner retains its original TUN descriptor and immutable session settings. Tor, IPtProxy and Hev run in the same private, non-exported :native_engine process; only the engine process receives duplicated tunnel FDs. IPC uses explicit commands, owner Binder identity, same UID, a dedicated control looper and bounded worker calls. Native failures retire that process. The supervisor never starts a replacement until the old binding is released and Binder death confirms that the previous process and its native forwarding worker cannot continue. The three permitted recovery attempts use 1/3/9-second backoff, wait while the underlying network is absent, respect the automatic recovery preference/Always-on, and never fall back to direct Tor for bridge sessions. If retirement cannot be confirmed, no replacement starts; the app reports uncertainty rather than asserting protection. A complete VPN-owner process death is not covered by engine isolation; Android lockdown remains necessary for OS-enforced containment.

The low-importance ongoing connection notification provides app launch, Disconnect during an active session, and New circuit only when Tor and forwarding report ready. New circuit uses the existing rate-limited command and does not promise a changed IP or closure of existing streams. Recovery and disconnect states are shown; the notification is removed on confirmed disconnect/service end. Android 13+ asks for notification permission on first connection; denial does not prevent VPN consent, but the drawer controls may be unavailable according to Android settings. No claim of privacy or device performance is implied by native readiness or a Tor-only exit check.

Verification: source-level candidate only. The pure recovery supervisor was exercised locally (11 checks, including bounded retries, retirement/forwarding proof and offline waiting). Actual Android IPC, manifest merging, native crashes/hangs, descriptor ownership, notification action delivery, cancellation and packet-level containment require Android qualification. No Android build or release initiated.


## RC3 native user experience enhancements

Owner-approved additions: adaptive connection/recovery ring respecting system animation settings, optional standard in-app touch feedback, adaptive launcher icon retaining the original color mark and using the existing power symbol as Android 13+ monochrome artwork, local sampled tunnel upload/download counts, offline setup-guide privacy tips, and offline VeylRoute Nexus artwork unlocked with seven timely taps on About's version card. Nexus displays fictional nodes and Adam Knight credits, without reading or changing the connection. Counters remain in memory for one session and may undercount bytes lost between samples or restarts. No extra permissions, dependencies, network calls or production-signing changes. Candidate 1.0.0-rc.3 (10013), debug build 10012; stable reserved at 10014 or higher. Device behavior remains unqualified.


## User-facing version policy

Use conventional major.minor.patch versions, beginning with 1.0.0, in the Android package and normal interface. Test status remains a separate disclosure, not a suffix to the version name. Internal version codes must increase across successive installable builds: current debug 10014, qualification 10015, reserved stable 10016 or higher. Debug and qualification APK filenames explicitly identify their status. The public stable tag/asset convention and existing checksum, version-code, signer, consent and qualification gates remain unchanged. This naming change does not qualify or publish the app.


## Nexus release integration (current policy)

Android display branding is VeylRoute Nexus; package, logo, public identity and routing architecture are unchanged. All builds report 1.0.0. Debug 10016, non-debuggable qualification 10017, stable reserved 10018 or higher. Stable tag: `android-v1.0.0`; exact GitHub APK name: `VeylRoute-Nexus-Android-1.0.0.apk`; checksum manifest: `SHA256SUMS-Android.txt`. The updater rejects debug/qualification assets and retains existing signer, version and digest checks. The two-secret protected automatic signing procedure in SIGNING.md supersedes older manual-dispatch, secret and bundle-passphrase instructions. Successful owner-authorized `[android build]` pushes on `develop/android` automatically start qualification signing; manual dispatch remains optional. Existing environment rules apply; public release and device acceptance remain separate gates. Compilation, production signing, independent owner certificate comparison and device acceptance must be confirmed; no public release is implied by this integration.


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

