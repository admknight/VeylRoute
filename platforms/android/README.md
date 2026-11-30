# VeylRoute Nexus — Android

**Current public release: [1.0.0](https://github.com/admknight/VeylRoute/releases/tag/android-v1.0.0)** · [Download signed APK](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/VeylRoute-Nexus-Android-1.0.0.apk) · [SHA-256 checksum](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/SHA256SUMS-Android.txt).

Android 10+ (ARM64, ARMv7, x86-64). The complete Android implementation and current documentation live on the independent [develop/android branch](https://github.com/admknight/VeylRoute/blob/develop/android/platforms/android/README.md); the exact release source is [android-v1.0.0](https://github.com/admknight/VeylRoute/tree/android-v1.0.0/platforms/android). Build, signing and release publication passed [GitHub CI](https://github.com/admknight/VeylRoute/actions/runs/46353801623). Device privacy, recovery and actual network behavior remain unverified. Do not rely on the app for sensitive activity.

---

## Historical foundation on main (0.1.0-dev)

The text below describes the historical source snapshot on this branch, not the capabilities of the publicly released APK.

**Status: Android GUI developer foundation only. NOT a VPN, Tor client, or privacy-protection application.**

The UI uses Android Kotlin and Compose/Material 3, informed by the maintained `admknight/scopegrid` Android application: native Android app structure, isolated GitHub and Play distribution flavors, Android CI and explicit security-gated release phases. No inverter application logic, credentials or signing keys were copied.

## Source and scope

- App ID: `com.admknight.veylroute` (public project identity)
- Original VeylRoute logo, extracted byte-for-byte from the published Linux v0.2.0 portable package; no logo redesign
- Pages: Home, Exits, Apps, Bridges, Settings, Updates, About
- `RoutingPolicy` returns **false for every connection attempt**, including when caller supplies `true` booleans: network/VPN capability has not been qualified
- No VPN service or Android VPN permission, no INTERNET permission, no Tor/obfs4/tun2socks binary, no installers or secret storage
- Separate `github` and `play` flavors; APKs are **developer builds**, not signed with a production release key

## Build

Uses Android Gradle Plugin 9.5.1, Kotlin/Compose 2.4.21 and Gradle 9.6.1, matching the verified ScopeGrid build versions from November 2026. Use JDK 17 and Android SDK 37.

```sh
cd platforms/android
gradle :app:testGithubDebugUnitTest :app:assembleGithubDebug
```

GitHub Actions performs the same tests and packages a **debug-signed developer APK**. Do not publish that APK as a stable release. A developer APK cannot provide Tor routing or real privacy protection.

## Remaining implementation/release gates

1. Source-vetted Android-compatible Tor + pluggable transport and TUN-to-SOCKS process with independent licenses and ABI checks.
2. Android `VpnService` permission and foreground-service lifecycle with user consent, cancellation, revocation, Always-on handling and per-app routes; no unsafe 'connected' indicator.
3. IPv4/IPv6 DNS containment and fail-closed behavior verified on real devices, including crashes, screen-off/background restrictions and network switching.
4. Secure bridge storage, selected-country behavior, New Circuit via authenticated Tor control, activity logs and status.
5. GitHub-vs-Play user-approved update channel, SHA-256 and signing-key continuity, self-update rejection while active, and rollback/upgrade evidence.
6. Android device/emulator tests and observed app-routing/privacy results before shipping a functioning edition.

Windows v3.0.1 stable and Linux v0.2.0 experimental are locked and not affected by this foundation.
