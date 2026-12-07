# Features and compatibility

## Voice and audio

Companion recognizes German and English locally using packaged speech models. It can follow the Speediance language setting or use a fixed language. Common command variations work. Ambiguous weight numbers are rejected. The status indicator shows the microphone and the command outcome. A microphone can remain enabled until it is turned off.

A BOYA mini 2 was tested with stereo AirPods playback and Speediance announcements. The AirPods microphone switched audio to headset call mode on the tested device. USB and touchscreen availability after standby depend on the device.

## Spotify and shared devices

Companion stores account mappings by authenticated Speediance profile. On a detected profile change, it clears the old cover and title, locks track controls, and rechecks the local Spotify account on the first Play tap. The signed-in account is read from the Spotify account menu. Duplicate visible account names are rejected. The local App Remote API does not expose a stable account ID that Companion can use for this check.

After verification, the compact player controls the existing Spotify session. Family App Remote access is optional and depends on a valid Spotify developer configuration and user consent. The normal mini-player uses local Android media controls when appropriate. Spotify search, playlist browsing and a reliable Spotify Connect cold start are outside the verified beta scope.

## Planning and calendar

The training dialog supports duration in 15-minute steps, warm-up, cool-down, workout type, muscle selection, rest interval, minimal setup changes and free-text instructions. The workout history and muscle view depend on available profile data. The planner uses exercise exclusions, body-region exclusions and historical training data where available. Unclear constraints or exercise recommendations require review.

An import preview shows exercises, sets, reps and weights. Confirm missing weights before import. Companion saves and reads back the Speediance template and calendar entry. **Go to workout** opens the template details. Training starts from Speediance only when the user chooses to start it.

The optional family view stores separate preferences and approved plans. Parental approval and PIN settings are configurable. Direct ChatGPT draft generation is intended for adults. Advanced profile migration can use the private paired data tools. Never share the configuration or its secrets.

## Native training controls

The tested version was Speediance 3.15.02. Actions are limited to supported screens and recognized device states. Weight changes require load off and a valid weight increment. Guided readback checks the exercise, set and side in the Speediance model. A separate motor-controller confirmation is unavailable. Follow the [testing and safety guide](beta-testing.md).
