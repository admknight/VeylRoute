#!/usr/bin/env python3
"""Download only the pinned Android development engine artifacts, verify before use."""
import hashlib
import pathlib
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
LIBS = ROOT / "app" / "libs"
GEOIP = ROOT / "app" / "src" / "main" / "assets" / "tor-geoip"
GEOIP_REV = "2a19e4e8ac21c6f59d6c2efc503b000967932602"
GEOIP_FILES = (
    ("geoip", 9895356, "268ae8a544cd6175f2a8aa5501bcbe191ec47562", "f4c082786dcf75f97c49c99a9dcb223f7db41ff625359fe3f2bfbd03e6ee0b3d"),
    ("geoip6", 16342488, "8771aa3058e386d645113da537a394231e5a191b", "609d6c039be905a1b9900df487235d600f62d08ca07612dacbd5c59cea648502"),
)
# Ad and tracker blocklist (StevenBlack unified hosts, MIT), pinned by commit and SHA-256.
ADBLOCK = ROOT / "app" / "src" / "main" / "assets" / "adblock"
ADBLOCK_REV = "530c7dc68775478f7260c20dd943018a35c65595"
ADBLOCK_SHA256 = "e81e4f7c7bdbca3038eddefb35e32059929a8386be0a317f9f5d86a5bf68e35a"
ARTIFACTS = (
    ("tor-android-0.4.9.17.1.aar",
     "https://raw.githubusercontent.com/guardianproject/gpmaven/master/info/guardianproject/tor-android/0.4.9.17.1/tor-android-0.4.9.17.1.aar",
     "74d007c4ed6b5ff4fdadf3e2c3113fe7d7b4026717e633230cd8936a141a9ac3"),
    ("hev-socks5-tunnel-2.20.0.aar",
     "https://github.com/heiher/hev-socks5-tunnel/releases/download/2.20.0/hev-socks5-tunnel.aar",
     "ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9"),
    # Pluggable transports (Lyrebird obfs4/WebTunnel, Snowflake). Pinned by SHA-256 like the
    # other engines; Maven Central SHA-1 65c1845ed9b19eed6586d5e3fcdcf554c8c0db30 cross-checked.
    ("IPtProxy-5.9.0.aar",
     "https://repo1.maven.org/maven2/com/netzarchitekten/IPtProxy/5.9.0/IPtProxy-5.9.0.aar",
     "cf2e33983d80f3d731c1257540f9ca4a70b841781ac41adc6cbf500f2362c1a3"),
    # ZXing core (Apache-2.0), only for decoding bridge QR codes from a picked image.
    # Maven Central SHA-1 ca1349214a356cd7958651b2d5a0e1f3811a9c4b cross-checked.
    ("zxing-core-3.5.3.jar",
     "https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar",
     "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82"),
)

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def git_blob_digest(data):
    # Git object identity of the pinned upstream source, not an assertion of a release signature.
    return hashlib.sha1(f"blob {len(data)}\0".encode("ascii") + data).hexdigest()

def fetch_adblock():
    """Verify the pinned hosts file, then keep only its blocked domain names."""
    url = f"https://raw.githubusercontent.com/StevenBlack/hosts/{ADBLOCK_REV}/hosts"
    with urllib.request.urlopen(url, timeout=120) as response:
        data = response.read(8 * 1024 * 1024 + 1)
    if len(data) > 8 * 1024 * 1024 or hashlib.sha256(data).hexdigest() != ADBLOCK_SHA256:
        raise SystemExit("adblock list verification failed")
    domains = set()
    for line in data.decode("utf-8").splitlines():
        parts = line.split("#", 1)[0].split()
        if len(parts) >= 2 and parts[0] == "0.0.0.0" and parts[1] != "0.0.0.0":
            name = parts[1].strip().lower().rstrip(".")
            if name and all(c.isalnum() or c in "-._" for c in name) and "." in name:
                domains.add(name)
    if len(domains) < 10000:
        raise SystemExit("adblock list unexpectedly small")
    ADBLOCK.mkdir(parents=True, exist_ok=True)
    (ADBLOCK / "domains.txt").write_text("\n".join(sorted(domains)) + "\n", encoding="ascii")
    print(f"adblock: {len(domains)} domains")


def fetch_geoip():
    GEOIP.mkdir(parents=True, exist_ok=True)
    for name, size, blob, sha256 in GEOIP_FILES:
        target = GEOIP / name
        if target.exists():
            data = target.read_bytes()
            if len(data) == size and git_blob_digest(data) == blob and hashlib.sha256(data).hexdigest() == sha256:
                print(f"Verified GeoIP {name} sha256={hashlib.sha256(data).hexdigest()}")
                continue
        url = f"https://raw.githubusercontent.com/guardianproject/tor-android/{GEOIP_REV}/tor-android-binary/src/main/res/raw/{name}"
        request = urllib.request.Request(url, headers={"User-Agent": "VeylRoute-Android-Development"})
        with urllib.request.urlopen(request, timeout=90) as response:
            if not response.geturl().startswith("https://"):
                raise RuntimeError("Non-HTTPS GeoIP redirect")
            data = response.read(size + 1)
        if len(data) != size or git_blob_digest(data) != blob or hashlib.sha256(data).hexdigest() != sha256:
            raise RuntimeError(f"GeoIP source identity mismatch: {name}")
        tmp = target.with_suffix(".download")
        try:
            tmp.write_bytes(data)
            tmp.replace(target)
        finally:
            tmp.unlink(missing_ok=True)
        print(f"Verified GeoIP {name} sha256={hashlib.sha256(data).hexdigest()}")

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
    fetch_geoip()
    fetch_adblock()
