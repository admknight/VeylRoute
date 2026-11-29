# VeylRoute Android v1.0.0 — product baseline

## Governing intent
A GUI-first privacy-routing control center, designed to give users control of their own connection, routes and privacy, including restricted network environments. Android is a platform-native implementation of the same product, not a reduced-feature Tor frontend. Original icon, public project identity Adam Knight, MIT original code, and existing desktop editions are preserved. One public Android v1.0.0 release after qualification; internal debug builds only until then.

## Source-backed parity and acceptance
Source references: [Windows README](../../README.md), [legacy user guide](../../docs/USER-GUIDE.txt), [privacy H3](../../docs/VEYLROUTE-GUI-PRIVACY-H3.txt), [Windows v3.0.1 release](../../docs/RELEASE-v3.0.1.md), [Linux README](../linux/README.md), current Android branch and user physical-device feedback. Earlier product requirements recovered from accessible conversations; complete transcripts were not available. Use ScopeGrid as an architectural/UI reference without copying credentials, unrelated domain code, or private identity.

| ID | Required function | Build 10003 disposition / acceptance |
| --- | --- | --- |
| VR-A01 | First run and GUI-first control, explicit VPN consent, progress, cancellable start, safe Stop | Partial; test physical device, cancel/restart/revoke |
| VR-A02 | SystemWide / SelectedAppsOnly, explicit direct bypass, separate lists | Candidate source; confirm captured and bypass apps by packet trace |
| VR-A03 | Private obfs4, paste/validate/save/get bridge help, no direct fallback | Candidate source; verify dependency integrity and device bootstrap on restricted network |
| VR-A04 | WebTunnel / Snowflake alternative connection options | Candidate source: private WebTunnel, public Snowflake, automatic bridge pool; independently qualify on device, no direct fallback |
| VR-A05 | Fixed exit, selected pool, country availability and clear unknown state | Candidate source: country pool, random single country, explicitly requested disconnected Onionoo metadata; verify actual exit behavior |
| VR-A06 | Authenticated New Circuit, rate limit, before/after exit IP | Candidate source: explicit SOCKS-only TLS check and before/after comparison; no guarantee of new IP; test on device |
| VR-A07 | DNS provider choices and DNS/IPv6 containment, independent leak verification | Partial mapped DNS/dual-stack capture; provider controls pending; no direct DNS check traffic or unsupported privacy claim |
| VR-A08 | Fail-closed captured traffic, crash/network change recovery, Android Always-on/lockdown behavior | Partial; prove lifecycle, cancellation, revocation, stale state, and network changes |
| VR-A09 | Overview health, actual connection and readiness indicators, Preflight, live status, classified copyable diagnostics | Candidate source: preflight, health page, SOCKS exit check, progress, logs; verify actual runtime state, never equate bootstrap with protection |
| VR-A10 | Native app interface, search, system bars, mobile layout, first-run help, native notifications | Candidate source: consolidated navigation, first-run guide, app icons; visually inspect on device |
| VR-A11 | Component inventory and verified maintenance, About and channel-specific update | Candidate inventory and GitHub Android-only metadata check; actual update install, signing, integrity, rollback and component maintenance remain blocked pending production qualification |
| VR-A12 | Website-specific bypass | Prior request, unresolved design. Do not emulate with shared-CDN IP exceptions; document unsupported until a safe solution is verified |
| VR-A13 | Qualification | Both variants, ARM64/ARMv7/x86-64, runtime, DNS/IPv6, bridge failure, restricted-network test, signing and provenance; all required before publication |

## Platform constraints
Tor is primarily TCP; arbitrary UDP cannot be passed through as an ordinary VPN. Android app UID capture and Always-on semantics differ from desktop WFP/nftables. Browser fingerprinting protections are not supplied. Country availability is not connection assurance. A successful APK build is not evidence of safe routing. Do not promise unrestricted access on every network. Keep Windows and Linux baselines unchanged. Use release variants only after acceptance.

## Next unresolved functional work
Prioritize proven connection and bridge path on a real device, then complete recovery, privacy verification, exit availability/health, first run, Android-appropriate update flow, and alternative transports. Keep this file aligned with actual evidence; no checkbox-only claim of completion.
