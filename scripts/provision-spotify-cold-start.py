#!/usr/bin/env python3
"""Stage a separate signed entitlement for the paired family's Spotify cold-start test."""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile

from device_control import envelope
from family_planner import FamilyStore, encoded, private_file

REMOTE = "/sdcard/Android/data/de.monstercompanion.app/files/spotify-cold-start.json"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--family", action="store_true", help="Grant the existing family profiles access.")
    mode.add_argument("--disable", action="store_true", help="Revoke the family's experimental access.")
    parser.add_argument("--client-id", help="Public Spotify developer app ID once registered.")
    parser.add_argument("--db", type=Path, default=Path("diagnostics/family/family.sqlite"))
    parser.add_argument("--owner-key", type=Path, default=Path("diagnostics/family/owner.key"))
    parser.add_argument("--adb", default=str(Path.home() / "Library/Android/sdk/platform-tools/adb"))
    args = parser.parse_args()
    client_id = (args.client_id or "").strip().lower()
    if args.client_id and (args.disable or not re.fullmatch(r"[a-f0-9]{32}", client_id)):
        parser.error("--client-id requires --family and a public Spotify Client ID")
    if not args.db.is_file() or not args.owner_key.is_file():
        parser.error("Use the existing paired family database and owner capability")

    store = FamilyStore(args.db)
    try:
        store._owner(args.owner_key.read_text().strip())
        profiles = [row["profile_id"] for row in store.profiles()] if args.family else []
        if args.family and not 1 <= len(profiles) <= 16:
            raise SystemExit("The existing paired family profiles are missing or invalid.")
        grant = envelope(store._parent_device(), "spotify_cold_start",
                         {"profiles": profiles, "client_id": client_id}, 600)
        adb = [args.adb, "-s", args.serial]
        with tempfile.TemporaryDirectory(prefix="monster-spotify-grant-") as directory:
            signed = Path(directory) / "spotify-cold-start.json"
            private_file(signed, encoded(grant))
            subprocess.run(adb + ["push", str(signed), REMOTE + ".incoming"],
                           check=True, capture_output=True, timeout=15)
            subprocess.run(adb + ["shell", "mv", REMOTE + ".incoming", REMOTE],
                           check=True, capture_output=True, timeout=15)
        print(f"Family entitlement staged for {len(profiles)} profiles. "
              f"Spotify Client ID configured: {bool(client_id)}.")
    finally:
        store.close()


if __name__ == "__main__":
    main()
