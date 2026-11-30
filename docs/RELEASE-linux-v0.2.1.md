**Experimental preview.** Not privacy-qualified on real Linux systems.

- **Forwarded traffic is now guarded:** containers, virtual machines and hotspot clients can no longer bypass Tor while a session is active (traffic to public addresses is dropped; local/private networks stay reachable). Ruleset validated by the Linux kernel in an isolated namespace.
- The updater identifies the official repository by its permanent ID, so updates work after the rename.
- Code clean-up; 28/28 tests pass. Built from commit `89061a0`.

SelectedAppsOnly is still not implemented on Linux. Do not use on a production host until live Tor, DNS/IPv6 and recovery testing is done.
