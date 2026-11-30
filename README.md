<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=gradient&customColorList=12,14,18&height=185&section=header&text=VeylRoute Nexus%20Nexus&fontSize=58&fontColor=ffffff&animation=twinkling&fontAlignY=35&desc=Privacy%20Routing%20Control%20Center&descSize=18&descAlignY=57" width="100%" alt="VeylRoute Nexus — Privacy Routing Control Center">

**Your connection. Your route. Your privacy.**

[![Windows qualification & builds](https://github.com/admknight/VeylRoute/actions/workflows/windows-build.yml/badge.svg)](https://github.com/admknight/VeylRoute/actions/workflows/windows-build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-43A7FF.svg)](LICENSE)
[![Windows release](https://img.shields.io/badge/Windows-v3.0.1-43A7FF.svg)](https://github.com/admknight/VeylRoute/releases/latest)
[![Platform: Windows](https://img.shields.io/badge/platform-Windows%2010%2F11%20x64-2376d1.svg)](docs/BUILDING.md)
[![Windows status: stable](https://img.shields.io/badge/Windows-stable-43A7FF)](docs/RELEASE-CHECKLIST.md)
[![Android release](https://img.shields.io/badge/Android-v1.0.0-3DDC84.svg)](https://github.com/admknight/VeylRoute/releases/tag/android-v1.0.0)
[![Android builds](https://github.com/admknight/VeylRoute/actions/workflows/android-foundation.yml/badge.svg?branch=develop%2Fandroid)](https://github.com/admknight/VeylRoute/actions/workflows/android-foundation.yml)

[**Windows builds**](https://github.com/admknight/VeylRoute/actions/workflows/windows-build.yml) · [**Android APK**](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/VeylRoute-Nexus-Android-1.0.0.apk) · [**Android documentation**](https://github.com/admknight/VeylRoute/blob/develop/android/platforms/android/README.md) · [**Documentation**](docs/BUILDING.md) · [**Security**](SECURITY.md) · [**Roadmap**](docs/PLATFORMS.md) · [**Issues**](https://github.com/admknight/VeylRoute/issues)

</div>

---

## What is VeylRoute Nexus?

**VeylRoute Nexus** is a cross-platform graphical privacy-routing control center, originally developed for Windows. The Windows edition coordinates **Tor + obfs4** with **tun2socks + Wintun** and Windows network controls. The native Android edition, with Tor, Android VPN routing and integrated bridge support. A separate experimental Linux edition is also available.

The name blends *Veyl* (a stylized “veil,” suggesting privacy) with *Route* (the path internet traffic takes), and *Nexus* (a connected control center). All platform editions share the VeylRoute Nexus brand. Existing release filenames and internal compatibility identifiers remain unchanged.

> [!IMPORTANT]
> **Current stable release: Windows v3.0.1 (H6).** GitHub's Windows PowerShell/WPF checks passed **37/37**, and both editions compiled. The H6 binary is identical to its published release candidate and was promoted to stable by project-owner decision. Live self-update behavior was not independently tested here. The executables are unsigned; passing CI is **not** proof of anonymity or leak-free DNS.

## Android — VeylRoute Nexus

**[Download Android v1.0.0 APK](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/VeylRoute-Nexus-Android-1.0.0.apk)** · [Release notes](https://github.com/admknight/VeylRoute/releases/tag/android-v1.0.0) · [SHA-256 checksum](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/SHA256SUMS-Android.txt) · [Signing identity](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/ANDROID-IDENTITY.json) · [Android documentation](https://github.com/admknight/VeylRoute/blob/develop/android/platforms/android/README.md).

The first public Android release was published on November 30, 2026, as a non-prerelease. It uses the permanent production signing certificate and requires Android 10 (API 29) or later, with ARM64, ARMv7 and x86-64 support.

The native Kotlin/Compose app implements Tor VPN routing, automatic and manual bridge selection (obfs4, WebTunnel and Snowflake), fixed/pool/random exit selection, per-app routing, mapped DNS and optional Tor-routed DoH, circuit control, diagnostics, native-engine recovery, Material You themes, Quick Settings and GitHub-signed APK updates. GitHub distribution is separate from Google Play.

To install, download the APK, verify its checksum, then open it in Android's package installer and grant installation permission if required. Back up relevant settings before replacing any differently signed development build; Android may require that build to be uninstalled. Stop active VPN sessions before updating.

The [release CI](https://github.com/admknight/VeylRoute/actions/runs/46353801623) passed compilation, unit tests, native library and package checks, production signature verification, and automatic publication. **Independent device privacy, DNS/IPv6 containment, restricted-network reachability, recovery and signed-upgrade testing remain outstanding. Do not rely on this release for sensitive activity or assume anonymity or leak-free protection.**

[Release source](https://github.com/admknight/VeylRoute/tree/android-v1.0.0/platforms/android) · [Active Android branch](https://github.com/admknight/VeylRoute/tree/develop/android)

## Features at a glance — Windows

| Area | What the current Windows implementation offers |
| :--- | :--- |
| **Overview** | Connection state, live health summary, exit IP and compact privacy indicators |
| **Connection** | Tor bootstrap progress, obfs4 bridge support, cancellation and recovery paths |
| **Routing** | **SystemWide** and **SelectedAppsOnly** modes, with explicit configuration |
| **Exit locations** | Fixed-country, selected-country pool and country-availability information |
| **New circuit** | Authenticated Tor **NEWNYM** request, rate limiting, and an exit-IP comparison |
| **Diagnostics** | Status, Preflight, Health, Activity history and classified messages |
| **Safeguards** | Strict DoH / DNS firewall settings, IPv6 configuration, Edge controls, session restoration |
| **Updates** | Component inventory, verified Tor Expert Bundle workflow and package management |

### Connection health is not a promise of anonymity

VeylRoute Nexus distinguishes **Tor connected**, **safeguards configured**, and **independently confirmed protection**. In particular, DoH and firewall-rule presence cannot by themselves prove that every DNS request stayed inside Tor. A normal browser routed through Tor is **not** equivalent to Tor Browser's fingerprinting and isolation defenses.

Tor can acknowledge **New circuit** without assigning a new public IP. Existing connections are not forcibly moved to new circuits; the selected country restrictions remain in effect.

## Windows editions

| Edition | What you get | Status |
| --- | --- | --- |
| **Portable ZIP** | Extractable VeylRoute Nexus folder with a native `VeylRoute.exe` GUI launcher | Stable v3.0.1 (unsigned) |
| **Setup EXE** | Inno Setup installer, Start Menu integration and optional desktop shortcut | Stable v3.0.1 (unsigned) |
| **Source** | PowerShell 5.1 / WPF control center, C# launcher source, build scripts and tests | MIT-licensed original project code |

**Download Windows v3.0.1 stable:** [Setup EXE](https://github.com/admknight/VeylRoute/releases/download/v3.0.1/VeylRoute-Windows-v3.0.1-Setup.exe) · [Portable ZIP](https://github.com/admknight/VeylRoute/releases/download/v3.0.1/VeylRoute-Windows-v3.0.1-Portable.zip) · [SHA-256 checksums](https://github.com/admknight/VeylRoute/releases/download/v3.0.1/SHA256SUMS.txt) · [Release notes](https://github.com/admknight/VeylRoute/releases/tag/v3.0.1).

These are **unsigned stable-release binaries**, designated stable following the project owner's report of successful Windows testing. The separate [GitHub Actions build history](https://github.com/admknight/VeylRoute/actions/workflows/windows-build.yml) records source qualification and compilation. Downloaded Tor, Wintun and tun2socks binaries are **not bundled** with release/source artifacts.

### Basic requirements

- Windows 10 or Windows 11, **x64**
- Windows PowerShell **5.1**, .NET Framework 4.x and WPF
- Administrator approval (required for network-routing and firewall operations)
- Internet connectivity or verified local component imports for first-time provisioning
- A writable local installation/data location; **do not relocate an active session**

### First run

1. Extract the portable build or install the setup edition **only on a system where no old VeylRoute Nexus session is active**.
2. Launch **VeylRoute Nexus** and approve the required Windows elevation.
3. Use its component setup to provision and verify **Tor + lyrebird**, **Wintun**, and **tun2socks**. Add obfs4 bridges when required; never publish private bridge lines.
4. Choose your routing mode and exit preferences, save settings, then run **Preflight**.
5. **Connect → Health → Review Overview**. Use **Disconnect** for normal restoration, and **Recover** if a session does not restore cleanly.

The setup edition does **not** automatically migrate an existing portable folder or install third-party networking binaries. See [Building and installation notes](docs/BUILDING.md).

## About VeylRoute Nexus and smart updates

The **v3.0.1 (H6) stable release** adds a dedicated **About VeylRoute Nexus** page in place of the old sidebar copyright footer, with app/version details, developer credit **Adam Knight (@admknight)**, MIT acknowledgements and a simple **Check for updates** / **Download & update** flow.

The updater deliberately distinguishes an **installed Setup edition** from a **Portable edition** using an explicit edition marker. It checks **stable GitHub releases**, selects only the matching Setup EXE or portable ZIP, verifies the published SHA-256 checksum, and requires a disconnected session. Installed editions run the normal installer after the GUI exits; portable editions back up and update application files without replacing configuration, Tor, tun2socks or runtime data. The detailed Tor component updater remains on **Versions & updates**.

**Current stable:** [v3.0.1](https://github.com/admknight/VeylRoute/releases/tag/v3.0.1). The [v3.0.1 RC](https://github.com/admknight/VeylRoute/releases/tag/v3.0.1-rc1) is retained as a byte-identical, historical preview.

GitHub's Windows runner passed **37/37** isolated checks and compiled both H6 packages; the project owner authorized stable promotion of those same files. Live portable self-update, Setup upgrade and rollback are not independently demonstrated here. The prior stable [v3.0.0](https://github.com/admknight/VeylRoute/releases/tag/v3.0.0) remains available as an earlier version.

## How the Windows version works

```text
VeylRoute.exe (native C# launcher)
             │ UAC / Windows PowerShell 5.1
             ▼
WPF Control Center + GUI Worker
             │ status / config / log streaming
             ▼
TorTunnel Universal v3.5.1 engine
       ├── Tor + lyrebird (obfs4)
       ├── tun2socks + Wintun
       ├── Windows routing, DNS & firewall controls
       └── Stop / recovery and state restoration
```

The native EXE is a **launcher around the existing WPF/PowerShell application**, not a new native Tor networking implementation. Internal legacy engine filenames are retained where necessary for backward compatibility.

## Build and qualify on Windows

```powershell
# Windows PowerShell 5.1 / no live network changes:
.\tests\VERIFY-WINDOWS.cmd

# Build native Windows launcher:
.\packaging\BUILD-WINDOWS.ps1

# Build launcher and Inno Setup installer (requires Inno Setup):
.\packaging\BUILD-WINDOWS.ps1 -BuildInstaller
```

On pushes and pull requests touching the application, [GitHub Actions](https://github.com/admknight/VeylRoute/actions/workflows/windows-build.yml) runs isolated checks on a Windows runner. Successful runs upload a portable ZIP, a setup EXE and SHA-256 checksums. Routine builds do **not** perform live Tor/Wintun traffic tests, automatically publish public Releases or sign binaries.

### Repository map

```text
.github/workflows/  Windows build and qualification
_internal/          TorTunnel engine, workers, recovery and updater
ui/                 PowerShell/WPF GUI and icons
config/             Public defaults (private bridges excluded)
packaging/          Native EXE launcher and Inno Setup sources
tests/              Isolated Windows qualification suite
docs/               Setup, security, provenance and future platforms
tools/              Repository maintenance/import helpers
```

## Platform availability

| Platform | Status |
| --- | --- |
| **Windows 10/11 x64** | v3.0.1 stable release (H6 binaries) |
| **macOS** | Planned — no app/build yet |
| **Linux** | [Experimental v0.2.0 CLI + 11-page GUI](platforms/linux/README.md) · [Debian / portable downloads](https://github.com/admknight/VeylRoute/releases/tag/linux-v0.2.0-experimental) · custom icons, dock identity, optional tray, Linux updates · **not yet privacy-qualified** |
| **Android 10+** | [VeylRoute Nexus v1.0.0](https://github.com/admknight/VeylRoute/releases/tag/android-v1.0.0) · [Signed APK](https://github.com/admknight/VeylRoute/releases/download/android-v1.0.0/VeylRoute-Nexus-Android-1.0.0.apk) · [Android source and documentation](https://github.com/admknight/VeylRoute/blob/develop/android/platforms/android/README.md) · device privacy not independently qualified |

Cross-platform editions require independent routing, permissions and test gates. Linux now has a separate [Tor TransPort / nftables controller, XDG desktop integration, custom icons, optional status tray, 11-page GUI, per-user settings and Linux-specific app updater](platforms/linux/README.md); the [v0.2.0 Linux CI](https://github.com/admknight/VeylRoute/actions/runs/44593706249) passed 26/26 isolated tests, GUI smoke and isolated nftables lifecycle checks. **This is not a production privacy release**: live Tor, DNS/IPv6 containment and fail-closed recovery on actual Linux systems remain unverified. **SelectedAppsOnly remains unimplemented on Linux.** The app updater deliberately checks only stable *Linux* tags, not Windows Latest or experimental previews. Windows PowerShell/WPF does not run natively on Linux. See the [platform roadmap](docs/PLATFORMS.md).

## Security, attribution and licensing

Privacy-routing software deserves careful scrutiny. Security problems should be handled using [SECURITY.md](SECURITY.md), without posting private bridges, session state, IP addresses, Tor control cookies or credentials in public issues.

**Original VeylRoute Nexus source:** [MIT License](LICENSE), with the project's public developer attribution as **Adam Knight (@admknight)** in the current source. Public GitHub maintainer: **Adam Knight (@admknight)**. MIT applies to this repository's original code and documentation; **Tor, lyrebird, Wintun, tun2socks and other third-party tools retain their own licenses.** Windows downloads its networking components separately; Android packages its native dependencies and their available notices. Complete Android transitive/native notice verification remains outstanding. See [third-party notices](docs/THIRD-PARTY.md) and [Android dependency information](https://github.com/admknight/VeylRoute/blob/develop/android/platforms/android/README.md).

Contributions: [CONTRIBUTING.md](CONTRIBUTING.md). Release gates: [RELEASE-CHECKLIST.md](docs/RELEASE-CHECKLIST.md).

---

<div align="center">

**Maintained by [Adam Knight (@admknight)](https://github.com/admknight)**  
[Portfolio](https://admknight.github.io/) · [Source](https://github.com/admknight/VeylRoute) · [Actions](https://github.com/admknight/VeylRoute/actions) · [Issue tracker](https://github.com/admknight/VeylRoute/issues)

</div>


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

