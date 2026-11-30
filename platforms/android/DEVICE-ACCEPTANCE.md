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
