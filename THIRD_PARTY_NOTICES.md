# Third-party components

The build downloads the following components from their publishers. Library binaries and the German model are included in the locally built prototype APK, not committed to this repository. License texts are bundled under `assets/licenses` in the APK.

| Component | Version | Source | License |
| --- | --- | --- | --- |
| Vosk Android | 0.3.47 | [Alpha Cephei](https://github.com/alphacep/vosk-api), Maven Central | Apache-2.0 |
| Vosk small German model | small-de-0.15 | [Publisher's model list](https://alphacephei.com/vosk/models) | Apache-2.0 |
| JNA | 5.13.0 | [JNA](https://github.com/java-native-access/jna), Maven Central | Apache-2.0 OR LGPL-2.1; this prototype uses the Apache-2.0 option |

Android SDK components and D8 are build tools obtained from Google and are not shipped in the APK. Their licenses remain with their publishers. Spotify is installed separately, is not bundled or modified, and remains proprietary software of Spotify.
