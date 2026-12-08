# Monster Companion

Monster Companion is an independent Android overlay for the Speediance Gym Monster. It adds offline voice commands, a Spotify mini-player and profile-aware workout planning.

**Public beta 0.19.60.** Tested on one Gym Monster with Speediance 3.15.02. A fresh setup on another unit remains unverified. This beta is for testers comfortable with ADB and Android permissions.

## Read before using weight or load controls

**Experimental software. Weight commands and voice-controlled load activation are enabled.**

- **Manually verify the weight on the Gym Monster before every load activation.** With load off, check the selected exercise, set, side or combined mode, and the weight displayed by Speediance. Continue only if they match what you intend to use. Repeat the check after every change, including one made by voice.
- The overlay reads back Speediance's app model. It has no independent confirmation of the motor controller's stored setpoint. An earlier development build exhibited a discrepancy between the displayed value and the weight applied at activation. A spoken acknowledgment cannot replace the manual check.
- If the displayed value, device state or response is unclear, stop and keep the load off. Use the manufacturer's controls if Companion is unavailable.

You are responsible for the manual checks and for deciding whether to activate load. The beta is provided as is, without warranties. To the extent permitted by applicable law, the maintainers disclaim liability arising from use.

## Quick start

1. Download the signed APK from the [GitHub pre-release](https://github.com/rommelfs/monster-companion/releases/tag/v0.19.60-beta) and follow the [installation and setup guide](docs/quick-start.md) to install it over ADB.
2. Open Monster Companion, grant microphone and overlay permissions, and start the overlay. Enable its accessibility service for supported device controls.
3. Select a microphone and try a music or display command before using training controls.
4. Sign in to Spotify separately on the Gym Monster. In the mini-player, select **Link the active Spotify account** for your current Speediance profile. The first Play tap after a profile change checks the local Spotify account before starting.

## Features

| Area | What the beta includes |
| --- | --- |
| Overlay | Movable compact controls, optional startup after reboot, display rotation and microphone status |
| Voice | Offline German and English recognition, command variants, continuous listening while enabled, feedback and a recognition-only test mode |
| Training | Weight settings in supported free and guided training views, load controls, exercise and set navigation, rest controls, and guided workout pause and resume |
| Spotify | Play, pause, skip, artwork and track information, plus a separate account mapping for each Speediance profile |
| Workout planning | ChatGPT, Claude or Gemini drafts for adult profiles, duration, warm-up, cool-down, rest, equipment changes, exercise focus and free-text preferences |
| Review and calendar | Exercise and set preview, historical weights where available, review of missing weights and verified Speediance calendar delivery |
| Family | Optional profiles, preferences, selectable approved plans and configurable parental approval and PIN rules |

See the [voice command guide](docs/voice-commands.md), [feature and compatibility guide](docs/features.md), and [tester checklist](docs/beta-testing.md).

For API key setup and voluntary beta reports, see the [planning providers and diagnostics guide](docs/ai-planning-providers.md).

## Current limitations

- An initial Spotify Play check took about **7.6 seconds** on the tested unit. A deliberately mismatched account was blocked in **6.4 seconds**. The account check briefly used a split window in both trials.
- Some native controls require local ADB access. Guided set-weight readback on the tested version uses a read-only root helper. Installation alone does not establish hardware or firmware compatibility.
- With a device or separate USB microphone, Bluetooth media output can remain in stereo. Using the AirPods microphone switched the tested connection to headset call audio. The BOYA mini 2 and internal touch input may disappear after standby on the tested device, including in a test with Companion stopped.
- Calendar delivery and AI planning depend on supported Speediance and OpenAI sessions and available profile data. Review generated workouts before importing them.

## Development and privacy

The Android app is written in Java with native components and an embedded Python planner. Speech recognition runs on the device. Spotify and ChatGPT require their own sign-ins. Workout planning and calendar delivery use network services. The beta source snapshot excludes private diagnostic captures, account databases, credentials and signing keys. See [building from source](docs/build.md) and [third-party notices](THIRD_PARTY_NOTICES.md).

Monster Companion is independent of Speediance, Spotify and OpenAI.
