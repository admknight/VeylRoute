# VeylRoute Nexus for Windows 3.1.0 RC1

**Test build (pre-release).** The stable release stays 3.0.1 until this build and the 3.0.2 kill switch are tested on a real PC.

## What's new

- **Connection methods:** Built-in bridges (nothing to paste), Snowflake, My bridges (obfs4 or WebTunnel) and Direct Tor. **Get bridges for me** asks the Tor Project for bridges that work on your network.
- **Kill switch** from 3.0.2: if Tor drops, traffic is blocked instead of leaking.
- **Keep the same exit IP** for 10 minutes, 30 minutes or 1 hour.
- **Block ads and trackers** with one switch (AdGuard's free ad-blocking DNS, through Tor). It cannot block ads served from the same site as the content, such as YouTube video ads.
- **Redesigned Home** with one clear state, one Connect/Disconnect button and "Verified by check.torproject.org".
- Unsaved-changes notice on Home that opens the right page; simpler navigation.

## Please test

1. Connect with **Built-in bridges**, then with **Snowflake**. Home should show *Connected* and *Verified by check.torproject.org*.
2. While connected, end `tor.exe` in Task Manager. Websites should stop loading (kill switch). Disconnect should bring your internet back.
3. Turn on **Block ads and trackers**, save, reconnect, and open a site with lots of ads.

## Known limits

- Snowflake and WebTunnel look up their server names through Windows DNS, which goes through Tor while connected. If Tor fails completely, they cannot recover on their own; disconnect and connect again.
- Unsigned executables: Windows SmartScreen may warn before the first run.

Packages: `VeylRoute-Windows-v3.1.0-Setup.exe`, `VeylRoute-Windows-v3.1.0-Portable.zip`, `SHA256SUMS.txt`.
