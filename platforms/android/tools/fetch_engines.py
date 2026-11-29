#!/usr/bin/env python3
"""Download only the pinned Android development engine artifacts, verify before use."""
import hashlib
import pathlib
import urllib.request

LIBS = pathlib.Path(__file__).resolve().parents[1] / "app" / "libs"
ARTIFACTS = (
    ("tor-android-0.4.9.17.1.aar",
     "https://raw.githubusercontent.com/guardianproject/gpmaven/master/info/guardianproject/tor-android/0.4.9.17.1/tor-android-0.4.9.17.1.aar",
     "74d007c4ed6b5ff4fdadf3e2c3113fe7d7b4026717e633230cd8936a141a9ac3"),
    ("hev-socks5-tunnel-2.19.3.aar",
     "https://github.com/heiher/hev-socks5-tunnel/releases/download/2.19.3/hev-socks5-tunnel.aar",
     "ab6c581e6157680cfe5687ee7bbdcf95405c006c2db3701879ec44b9e5f83836"),
)

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def main():
    LIBS.mkdir(parents=True, exist_ok=True)
    for name, url, expected in ARTIFACTS:
        target = LIBS / name
        if target.exists() and digest(target) == expected:
            print(f"Verified cached {name}")
            continue
        tmp = target.with_suffix(".download")
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "VeylRoute-Android-Development"})
            with urllib.request.urlopen(request, timeout=90) as response, tmp.open("wb") as out:
                if not response.geturl().startswith("https://"):
                    raise RuntimeError("Non-HTTPS dependency redirect")
                while chunk := response.read(1024 * 1024):
                    out.write(chunk)
                    if out.tell() > 100 * 1024 * 1024:
                        raise RuntimeError("Dependency exceeds size limit")
            if digest(tmp) != expected:
                raise RuntimeError(f"SHA-256 mismatch: {name}")
            tmp.replace(target)
            print(f"Verified {name}: {expected}")
        finally:
            tmp.unlink(missing_ok=True)

if __name__ == "__main__":
    main()
