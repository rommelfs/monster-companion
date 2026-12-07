# Monster Companion 0.19.60 public beta

This source release matches the app version used for the latest Spotify account checks. It is an experimental, single-device-tested beta. See [quick start](quick-start.md), [known limits](features.md) and [the tester checklist](beta-testing.md).

## Included

- Local German and English speech recognition, a compact overlay and optional autostart.
- Per-profile Spotify account linking. The first Play tap checks the active account. Playback is blocked on mismatch.
- Profile-aware training commands, including experimental weight and load control.
- Workout drafting, preview, historical weights where available, and calendar delivery with readback.

## Test status

- A matching Spotify account started on the first Play tap in 7.6 seconds.
- A mismatched account stayed paused and was rejected in 6.4 seconds.
- The device used a split window during the account check. No full-screen Spotify window was observed in those trials.
- Fresh installation and compatibility on a second unit are pending. The published source is intended for build-from-source testing. Development APKs signed with different keys are not in-place updates of each other.

## Before activating load

Manually verify the exercise, set, side or combined mode, and displayed weight directly on the Gym Monster before **every** load activation. The user is responsible for making that check. The independent motor-controller setpoint is not verified by Companion.
