# Candidate cross-platform improvement register

Android is the current independent development target. Desktop versions remain unchanged. Candidate transferable principles for later evaluation (not implemented on desktop):

| Area | Candidate principle | Qualification needed |
|---|---|---|
| Connection policies | Explicit transport choice; automatic permitted-only selection, last observed usable method, bounded retry and no hidden direct fallback | Full reachability failure and recovery tests |
| Profiles | Separate routing rules, strict versioned preferences, encrypted secrets, portable secret-free settings | Platform-specific secure store and migrations |
| Network state | Honest distinction between capture, Tor readiness, tested exit and independently verified leak containment | Packet traces and platform-specific network isolation |
| Country data | Fresh snapshot zero distinct from stale/unknown; actual exit separate from preference | Tor data source and runtime exit verification |
| Updates | Separate distribution channels, signing identity continuity, verified artifacts and explicit release authorization | Platform-specific signing and update acceptance |
| UI | Four clear functional areas and visible honest connection state, with diagnostics secondary | Platform-native visual/accessibility qualification |

No cross-platform source merge is authorized by this register.
