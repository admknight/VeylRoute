# Android signing continuity

## Identity and separation

- GitHub package: `com.admknight.veylroute`. Keep it unchanged; increment the version code for each successive installable candidate. The current code uses 10007 for development and reserves 10008 for a future qualified release; future version codes must be advanced as needed.
- Existing development builds were signed by the standard runner debug key; the previous workflow did not retain that private key. Their exact installed signer is not confirmed. An old debug APK may require a one-time migration because an APK/certificate cannot recover its private key. Do not uninstall until settings have been preserved.
- Persistent development signing uses a **dedicated VeylRoute development key** to sign the GitHub debug APK. These are controlled testing artifacts, not public releases. Do not use the production signing key for debuggable APKs.
- Production GitHub signing and Google Play App Signing must be separately provisioned before stable release. With distinct development and production keys, a one-time migration to production is necessary unless a separately designed, supported signing-lineage migration is authorized and tested. For GitHub/Play interchangeability, use the same production app-signing certificate at initial Play enrollment and a separate Play upload key; otherwise treat the channels as separate install identities. No private key is included in repository source.

## One-time secure owner provisioning

Generate a unique PKCS#12 keystore locally using Android Studio or JDK keytool, with a strong private password and validity appropriate to the app lifetime. For example (interactive prompts, not command-line passwords):

```sh
keytool -genkeypair -storetype PKCS12 -keystore veylroute-development.p12 -alias veylroute-development -keyalg RSA -keysize 3072 -validity 10950
keytool -list -v -storetype PKCS12 -keystore veylroute-development.p12 -alias veylroute-development
```

Keep the keystore outside the repository; make an encrypted, recoverable owner-controlled backup. Do not send the key or passwords through chat, issues, logs or artifacts.

In repository Settings > Environments, create **android-development-signing**. Restrict deployment branches to `develop/android`; optionally require trusted reviewer approval. Add environment secrets:

| Secret | Value |
| --- | --- |
| VEYLROUTE_DEV_KEYSTORE_B64 | Base64 encoding of the keystore bytes |
| VEYLROUTE_DEV_STORE_PASSWORD | Store password |
| VEYLROUTE_DEV_KEY_ALIAS | Actual key alias |
| VEYLROUTE_DEV_KEY_PASSWORD | Key password (normally the same as the store password for PKCS12) |

Add an environment variable **VEYLROUTE_DEV_CERT_SHA256** with the certificate SHA-256 fingerprint from keytool. Colons and case are normalized. This fingerprint is public, not a password. If using GitHub CLI on a trusted local shell, pipe base64 into `gh secret set VEYLROUTE_DEV_KEYSTORE_B64 --repo admknight/VeylRoute --env android-development-signing`; use interactive secret entry for passwords. Do not echo any private data in a log. Do not replace the pinned fingerprint or key without explicit owner authorization.

## CI and acceptance

The ordinary two-variant debug build remains available for engineering; it must not be mistaken for the persistent-signed candidate. The signing job operates only on the repository's trusted Android branch, not on pull requests, and consumes the exact same-run GitHub development APK. It does not execute application build scripts with signing credentials. A wholly unprovisioned environment skips signed artifact production with a clear notice; partial settings, bad certificate or altered identity fail signing. The temporary keystore is deleted on exit. The signed artifact contains only the APK, hash, public fingerprint, package/version metadata and development warning. It is never a production release.

Run two successive signed builds, verify the same certificate SHA-256, increasing version codes and unchanged package ID. Stop the VPN, install the newer APK over the older persistent-signed APK, and confirm the existing settings, encrypted bridge store, app selection and profile data remain available. Android Keystore state can be lost after uninstall; verify the upgrade path without uninstalling. Verify mismatched-signer and downgrade rejection separately. Device upgrade retention is not proven by CI signature verification alone.

Production signing must retain its existing explicit qualification gate. Do not use any development key as a production or Play upload key.

Reference: https://developer.android.com/studio/publish/app-signing
