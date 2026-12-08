# AI providers for workout planning

On a Gym Monster already set up for on-device workout planning, open **AI account**. Use **Claude API konfigurieren** to enter an Anthropic API key, or **Gemini API konfigurieren** to enter a Gemini Developer API key from Google AI Studio. Saving the key selects that provider on this device. Choose **Zurück zu ChatGPT wechseln** to remove the locally stored API key and return to the existing ChatGPT connection.

Claude and Gemini use their developer APIs and are subject to their own API pricing and data terms. A Claude or Gemini chat subscription does not provide API access through this connector. Read the relevant provider's data terms before sending personal training context.

The API key is encrypted with Android Keystore and kept in the app's private storage. The selected provider receives the projected workout request and relevant training context when creating a draft. The same catalogue filters, adult-profile restrictions, validation and manual calendar review apply with all three providers.

See the [Gemini API data terms](https://ai.google.dev/gemini-api/terms) and [Anthropic Messages API documentation](https://platform.claude.com/docs/en/api/messages/create). Use synthetic or non-sensitive inputs when evaluating a provider.

## Sending a beta report

Reproduce the problem, then open **AI account → Planungsdiagnose ansehen und teilen**. Review the report before sharing. Select **Teilen** to choose an installed app, including email if available, or **Datei speichern** to save JSON to Downloads. If the Gym Monster has no email app, transfer the saved file using your existing ADB connection, then send it from your computer:

~~~sh
adb -s DEVICE:PORT pull /sdcard/Download/monster-companion-planning-diagnostics.json
~~~

Reports show the app version, Android API level, and the most recent 20 planning events within seven days. Events include the provider, stage, timestamp, duration and a limited status code. The app does not include credentials, prompts, model output, workout details or account IDs in this report. Nothing is sent automatically. Use **Planungsdiagnose löschen** to clear the local history.

### Scan an email draft with your phone

In Companion 0.19.62 or later, open the report preview and select **Show email QR code**. With the phone's camera, scan the code and open the email draft addressed to **companion@rommelfangen.de**. Review the text, add a short description of the problem, and send it if you choose. The QR includes the latest eight events at most. Companion generates the code offline and makes no network request for this export. The full JSON remains available through the existing export.
