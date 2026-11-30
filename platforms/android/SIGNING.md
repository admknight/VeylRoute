# VeylRoute Nexus Android production signing and qualification

## Approved policy

Use the existing owner-controlled permanent PKCS12 production certificate, alias `veylroute-production`. The previous development certificate is retired and prohibited. Preserve package ID `com.admknight.veylroute`, versionName `1.0.0`, debug version code 10016, qualification 10017, stable reserved 10018 or higher. Stable tag `android-v1.0.0`, asset `VeylRoute-Nexus-Android-1.0.0.apk`, manifest `SHA256SUMS-Android.txt`. Public distribution is authorized by the current owner-approved policy below; signing and integrity checks remain mandatory. Qualification and debug APKs keep explicit test filenames. Same-signer upgrades and settings retention must be tested. Do not delete existing installations before preserving relevant settings.

## Two GitHub secrets

Use the already created production key; do not regenerate it. In the protected `android-production-signing` environment (or repository Actions secrets), configure:

- `ANDROID_KEYSTORE_BASE64`: base64 of the original production PKCS12 file.
- `ANDROID_KEYSTORE_PASSWORD`: PKCS12 password, used for both store and key.

Restrict the signing environment to `develop/android`. Automatic qualification signing does not require a manual workflow launch; any separately configured environment protection rules still apply. The workflow pins the public certificate SHA-256 recorded by successful production signing run 46352648819; the optional owner variable must also agree if configured. The owner should independently compare this public fingerprint with their original keystore certificate. Do not share private keys, passwords, or base64 values. Keep encrypted independent backups of the exact original PKCS12 file and password.

## Build and qualification

On `develop/android`, pushes containing the explicit owner-authorized [android build] marker can compile both debug variants and a non-debuggable unsigned qualification candidate. After successful compilation and packaging checks, production qualification signing runs automatically on those marked pushes or on an optional manual dispatch, using the protected environment. Pull requests, other branches and unmarked pushes cannot sign. The signing job does not check out or execute application source with credentials. It checks input hash, package, version, manifest, expected alias, retired certificate rejection and actual APK signature. Public distribution runs only for explicitly release-marked pushes; device qualification is tracked independently. Production credentials remain temporary and are cleaned up.

Open the automatic [Android workflow](https://github.com/admknight/VeylRoute/actions/workflows/android-foundation.yml) run for the marked `develop/android` push; approve the environment only if a separate GitHub protection rule requires it. Download artifact `VeylRoute-Android-encrypted-qualification`. Public repository artifacts are not private by default; the bundle is AES256-encrypted. To avoid a third secret, the passphrase is derived from the exact original secret PKCS12 bytes using a domain-separated SHA-256. It is never logged or uploaded. Re-exporting the same key into a different PKCS12 file will not produce the same passphrase.

On the owner's device, with Termux or a trusted shell, use the exact original keystore file:

```sh
umask 077
gh run download RUN_ID -R admknight/VeylRoute -n VeylRoute-Android-encrypted-qualification
passfile="$(mktemp)"
trap 'rm -f "$passfile"' EXIT
{ printf '%s\n' 'VeylRoute-Nexus-qualification-bundle-v1'; cat "$HOME/veylroute-keys/veylroute-production.p12"; } | sha256sum | cut -d' ' -f1 > "$passfile"
gpg --batch --pinentry-mode loopback --passphrase-file "$passfile" --output candidate.tar --decrypt VeylRoute-Android-qualification.tar.gpg
rm -f "$passfile"
mkdir -p candidate
tar -xf candidate.tar -C candidate
(cd candidate && sha256sum -c SHA256SUMS.txt)
cat candidate/IDENTITY.txt
```

Compare the public certificate SHA-256 with the original keytool fingerprint. Install only the verified qualification APK for controlled tests per DEVICE-ACCEPTANCE.md. It is not a stable or privacy-qualified release. Never distribute the private keystore or derived passphrase. Google Play signing and distribution remain separate. Windows and Linux releases remain unchanged.


## Current public distribution policy (supersedes historical publication holds)

Owner authorizes immediate public Android distribution and automatic publication for intended releases. Push a commit on `develop/android` with `[android release]` to run the complete build, signing, independent signature verification and GitHub publication pipeline. Routine `[android build]` pushes retain the encrypted qualification artifact. Update `platforms/android/version.properties` before each new release; use a higher semantic version and version code (advance code by at least three for the next debug, qualification and public builds). Public 1.0.0 uses code 10018. Public release uses the permanent production signer SHA-256 `163d97dfcad8290710547d8e854c0fec4e976d0c6a538212a03f88720956e424`; two existing signing secrets are unchanged. Existing releases and tags must not be overwritten; Android does not replace the Windows latest-release designation. No manual dispatch or additional approval is required by the workflow. Independent device/privacy, upgrade and native/transitive notice qualification remain outstanding until verified; public availability does not establish those claims. In-app and release-note warnings remain explicit. No unrelated desktop or Play publishing changes.


## Unified branding and repository migration

VeylRoute Nexus is the product name across Android, Windows, Linux and future platforms. The intended GitHub repository name is `VeylRouteNexus` (under `admknight`); repository ID `1463968322` remains unchanged. CI publication authorizes this permanent repository ID instead of its mutable name. The next Android build resolves the official repository using that ID, accepts only its old/new exact release URL paths and retains APK hash, package, signer and version checks. Existing Android 1.0.0 binaries are unchanged; after renaming, install a newer verified APK manually if the old updater cannot follow the repository redirect. Never recreate the old repository name while installations still depend on it. Android's package ID, production certificate and release tags are unchanged. Existing desktop binaries retain historical branding until separately rebuilt and released.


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

