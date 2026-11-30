# Android production signing and qualification

## Approved policy

Use a newly generated owner-controlled production certificate for non-debuggable qualification candidates and future stable GitHub releases. Retire the previous development keystore and its credentials; never reuse it for production. Do not publish any production-signed APK before the release acceptance gate. The package stays com.admknight.veylroute. All builds of the first Android version report versionName 1.0.0. Current qualification version code 10015, debug 10014; planned stable version code 10016 or higher. Qualification artifacts retain an explicit qualification filename and remain private when signed. Increment the candidate version code for every successive installable candidate and reserve a higher code for stable. Do not treat a successful signing job as runtime qualification. Existing debug installations may require one clean transition; do not uninstall before preserving relevant settings. Subsequent valid same-signer upgrades are intended to retain settings and must be tested. No desktop changes.

## Owner provisioning (Android phone)

Install Termux from its official F-Droid distribution (https://f-droid.org/packages/com.termux/). Avoid mixing differently signed Termux distributions. In Termux run `pkg update` and `pkg install openjdk-21 gh gnupg`. If a package is unavailable, stop and resolve the package source before proceeding. Generate a fresh key in private app storage (never overwrite an existing key):

```sh
umask 077
mkdir -p "$HOME/veylroute-keys"
cd "$HOME/veylroute-keys"
if [ -e veylroute-production.p12 ]; then
  echo "Existing key: do not overwrite"
else
  keytool -genkeypair -storetype PKCS12 -keystore veylroute-production.p12 -alias veylroute-production -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=VeylRoute, O=VeylRoute"
fi
keytool -list -v -storetype PKCS12 -keystore veylroute-production.p12 -alias veylroute-production
```

Choose a strong unique password at the interactive prompt, and retain encrypted, independently recoverable backups of the keystore and password before using it. Termux data is deleted by uninstall. Never send key/password to chat, commit them to Git or use an online key generator.

At https://github.com/admknight/VeylRoute/settings/environments create environment `android-production-signing`, restrict deployment to exactly `develop/android` and configure a trusted reviewer if supported. Then authenticate GitHub CLI on your own phone via `gh auth login`; follow the device-login prompts, use the account authorized to administer this repository, and do not share the code/token.

```sh
export GH_REPO=admknight/VeylRoute
cd "$HOME/veylroute-keys"
base64 -w 0 veylroute-production.p12 | gh secret set VEYLROUTE_PROD_KEYSTORE_B64 --env android-production-signing
gh secret set VEYLROUTE_PROD_STORE_PASSWORD --env android-production-signing
printf '%s' veylroute-production | gh secret set VEYLROUTE_PROD_KEY_ALIAS --env android-production-signing
gh secret set VEYLROUTE_PROD_KEY_PASSWORD --env android-production-signing
gh secret set VEYLROUTE_RC_BUNDLE_PASSWORD --env android-production-signing
gh variable set VEYLROUTE_PROD_CERT_SHA256 --env android-production-signing
```

Use the keystore password for both store and key password with PKCS12. The bundle password is a DIFFERENT strong passphrase (at least 20 characters); it is needed to decrypt the testing artifact. The public SHA-256 variable is the certificate fingerprint from keytool, not the private key. Password entry is interactive; no secret appears in shell history. Stop on any error. Remove the retired development environment secrets if provisioned. Do not replace the production key or fingerprint later without a supported migration.

## Build and qualification

On develop/android the workflow runs only when manually dispatched (or an applicable pull-request workflow is authorized); push builds are disabled. When explicitly authorized, CI runs debug variants and builds an unsigned non-debuggable GitHub release candidate. The signing job is manual-only, restricted to develop/android and the production environment. It does not check out or execute Gradle/application source with the production secret; it consumes the unsigned candidate from the same run. It rejects missing credentials, the retired development certificate, certificate mismatch, unexpected package/version, and debuggable manifests. No public stable release or Play release is created. The signed APK is encrypted before artifact upload because public repository workflow artifacts are readable by signed-in users with repository access. Temporary signing files are removed. The encryption passphrase stays with the owner.

Manually run the Android workflow on develop/android (Actions > Android v1.0 development build > Run workflow). Approve the production environment if required. Download artifact VeylRoute-Android-encrypted-qualification. In Termux use `gh run download RUN_ID -R admknight/VeylRoute -n VeylRoute-Android-encrypted-qualification`, then:

```sh
umask 077
gpg --output candidate.tar --decrypt VeylRoute-Android-qualification.tar.gpg
mkdir -p candidate
tar -xf candidate.tar -C candidate
(cd candidate && sha256sum -c SHA256SUMS.txt)
cat candidate/IDENTITY.txt
```

Enter the separate bundle passphrase when prompted. Compare the identity certificate to the owner-generated fingerprint. Transfer only the APK to device Downloads or open via your device file manager; do not move private keys to shared storage except as an encrypted backup under your control. Test in-place installation, retention, routing and leak behavior per DEVICE-ACCEPTANCE.md before publication. Android may require installer permission. GitHub stable updates must be signed by the same production key; Google Play App Signing requires a separate upload key and explicit enrollment using the same app-signing identity if channel interchangeability is desired. Do not use the retired development key.

References: https://developer.android.com/studio/publish/app-signing ; https://cli.github.com/manual/gh_secret_set ; https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts
