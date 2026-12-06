# Third-party components

The build downloads the following components from their publishers. Library binaries and both speech models are included in the locally built prototype APK. License texts are bundled under `assets/licenses` in the APK.

| Component | Version | Source | License |
| --- | --- | --- | --- |
| Vosk Android | 0.3.47 | [Alpha Cephei](https://github.com/alphacep/vosk-api), Maven Central | Apache-2.0 |
| Vosk small German model | small-de-0.15 | [Publisher's model list](https://alphacephei.com/vosk/models) | Apache-2.0 |
| Vosk small US English model | small-en-us-0.15 | [Publisher's model list](https://alphacephei.com/vosk/models) | Apache-2.0 |
| JNA | 5.13.0 | [JNA](https://github.com/java-native-access/jna), Maven Central | Apache-2.0 OR LGPL-2.1; this prototype uses the Apache-2.0 option |
| CPython Android embeddable runtime | 3.14.10 | [Python Software Foundation](https://www.python.org/downloads/release/python-31410/) | PSF and bundled components, see `device-planner.zip/lib/python3.14/LICENSE.txt` |
| IANA time zone data (Python tzdata) | 2026.2 | [tzdata](https://pypi.org/project/tzdata/2026.2/) | Apache-2.0; license in `device-planner.zip/licenses` |

Android SDK components and D8 are build tools obtained from Google and are not shipped in the APK. Their licenses remain with their publishers. Spotify is installed separately, is not bundled or modified, and remains proprietary software of Spotify.

## Optional local ChatGPT host dependencies

These packages are installed only in the private project Python environment; they are not shipped in the Android APK. Their license files are distributed with their packages.

| Component | Version | Source | License |
| --- | --- | --- | --- |
| PyJWT | 2.15.1 | [PyPI](https://pypi.org/project/PyJWT/) | MIT |
| cryptography | 51.0.0 | [PyPI](https://pypi.org/project/cryptography/) | Apache-2.0 OR BSD-3-Clause |
| cffi | 2.1.1 | [PyPI](https://pypi.org/project/cffi/) | MIT-0 |
| pycparser | 3.12 | [PyPI](https://pypi.org/project/pycparser/) | BSD-3-Clause |

## Speediance-Muskelansicht zur Laufzeit

Die optionale Muskelansicht liest Hersteller-Texturen und SVG-Regionen aus der auf dem Zielgerät installierten Speediance-App. Diese Assets sind nicht Bestandteil dieses Repositorys oder der Companion-APK. Parser, Canvas-Anbindung und profilgebundene Datenprojektion sind eigene Implementierungen.
