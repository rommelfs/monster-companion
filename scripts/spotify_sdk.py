"""Pinned dependencies for Spotify App Remote."""
import hashlib
import urllib.request
import zipfile

REMOTE = "spotify-app-remote-release-0.8.0.aar"
GSON = "gson-2.11.0.jar"
DEPENDENCIES = {
    REMOTE: (
        "https://github.com/spotify/android-sdk/releases/download/v0.8.0-appremote_v2.1.0-auth/" + REMOTE,
        "b5a6dd880eaf01f63a871cba9ef7af77c341f8a94ffc8fdf2e9021f9a9d4c198",
    ),
    GSON: (
        "https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.11.0/" + GSON,
        "57928d6e5a6edeb2abd3770a8f95ba44dce45f3b23b7a9dc2b309c581552a78b",
    ),
}


def prepare(cache):
    cache.mkdir(parents=True, exist_ok=True)
    for name, (url, digest) in DEPENDENCIES.items():
        path = cache / name
        if path.is_file():
            data = path.read_bytes()
        else:
            with urllib.request.urlopen(url, timeout=30) as reply:
                data = reply.read(4 * 1024 * 1024)
        if hashlib.sha256(data).hexdigest() != digest:
            raise SystemExit(f"Checksum mismatch: {path}")
        if not path.is_file():
            path.write_bytes(data)
    jar = cache / "app-remote.jar"
    with zipfile.ZipFile(cache / REMOTE) as archive:
        jar.write_bytes(archive.read("classes.jar"))
    return jar, cache / GSON
