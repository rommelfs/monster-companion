# Quick start

This beta has been tested on one ARM64 Gym Monster with Speediance 3.15.02. Installation requires a computer. A clean setup on a second unit is pending beta feedback.

## Install from a computer

1. With the Gym Monster idle and load off, enable the device's supported Android debugging interface. Keep debugging on a trusted local network. Install Android SDK Platform Tools on the computer.
2. Download **monster-companion-0.19.60-beta.apk** from the [GitHub pre-release](https://github.com/rommelfs/monster-companion/releases/tag/v0.19.60-beta). Connect to the device's authorized debugging endpoint and install the APK. Replace DEVICE:PORT with the actual address.

   ~~~sh
   adb connect DEVICE:PORT
   adb -s DEVICE:PORT install -r monster-companion-0.19.60-beta.apk
   ~~~

3. Open **Monster Companion**. Allow **Microphone** and **Display over other apps**. Enable the Companion accessibility service for supported Speediance controls. Android's system settings permission is used for screen rotation.
4. Select **Start overlay** and return to Speediance. Confirm you can close the overlay and use the touchscreen.
5. Select the device microphone, a USB microphone or a Bluetooth headset. Start with **Pause music** or **Rotate screen**. Recognition-only mode displays commands without executing them.

Android requires an update APK to use the same signing certificate as the installed app. The public beta uses a dedicated signing certificate. Older development builds use a different key. If Android rejects an update, preserve local data and use a build signed with the original certificate.

## Spotify

1. Sign in to Spotify on the Gym Monster. Each user adds their own account in Spotify.
2. Return to your Speediance profile. In the Companion mini-player, choose **Link the active Spotify account**. The account mapping is stored locally for this profile.
3. Tap **Play**. After a profile change, the first tap checks the active account in a split window. If it matches, playback starts. If there is a mismatch or the check is unavailable, the player offers account confirmation. Enter any Spotify PIN directly in Spotify.

## Optional setup

- **Native controls.** Device and firmware support, the local debugging transport and a valid native profile mapping are required for experimental weight control. Existing paired setups can use **scripts/provision-local-control.py** with their own private owner key and profile store. Generic one-click setup for these features is pending.
- **Planning.** Adult users connect through the Companion ChatGPT account screen. Review the draft, resolve any missing weights and confirm before transferring it to the Speediance calendar. Opening a template leaves training activation to the user.
- **Guided readback.** The tested guided set-weight readback needs an existing compatible read-only root helper. Skip guided weight tests when this dependency is unavailable.

Read the [manual load safety procedure](beta-testing.md#weight-and-load) before using any weight or load command.
