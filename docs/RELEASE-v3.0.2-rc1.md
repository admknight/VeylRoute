**Release candidate for testing — not yet stable.** Windows 3.0.1 remains the stable release until this build passes a live test on a real PC.

## What's new
- **System-wide kill switch.** While connected, Windows Filtering Platform filters block every connection outside the Tor tunnel. Only the tunnel, your bridges, apps you excluded, DHCP and (optionally) your local network may use the normal connection. If Tor or tun2socks stops, traffic is blocked instead of falling back to your ISP. Other programs' firewall rules can't override it. Disconnect, Recover, Emergency Reset or a restart always removes it.
- **Self-test on every connect:** after enabling the kill switch, the app proves that a direct connection outside the tunnel fails, or it refuses to finish connecting.
- New settings: *Kill switch* and *Allow local network* (both on by default). The Privacy panel shows the kill-switch state.
- **App updates work again after the repository rename.** The updater identifies the official repository by its permanent ID and no longer depends on GitHub's single "latest" release.
- Fixed a qualification test that could never detect a TLS-verification bypass.

## Upgrading from 3.0.1
The 3.0.1 updater can't follow the renamed repository, so install 3.0.2 manually once (Setup EXE over the existing install, or replace the portable folder keeping `config` and `runtime`). Later updates work in-app.

## Verification
CI: 39/39 Windows PowerShell 5.1/WPF checks passed, including a full kill-switch WFP transaction validated by Windows and aborted. Both packages built from commit `89061a0`. **Not yet tested live:** a real connected session with the kill switch, and the Setup upgrade path. Executables are unsigned. Passing CI is not proof of anonymity or leak-free protection.

Third-party engines (Tor, Wintun, tun2socks, lyrebird) are not bundled; the app provisions and verifies them.
