# Glasses and music

Open **Settings → Devices**. The top card shows the Meta AI connection separately from Bluetooth audio. Use **Audio output** to check where music is playing.

<img src="images/devices.png" alt="Devices with a Meta AI connection button, Bluetooth controls, output and PC sign-in" width="300">

## Use Bluetooth buttons

1. Pair the glasses with your phone and choose **Button controls**. Select the Bluetooth name of your glasses.
2. Choose **Double tap** or **Triple tap**, then **Resume or switch playlist**. A single tap still controls play and pause.
3. Play music in Simply Sound through your glasses. Pause, then try the button you mapped. It resumes your queue. Repeat during playback to switch playlists.

The order is favourites first and then alphabetical. Empty lists, Liked songs and audiobooks are skipped. With no other playable list, the current queue keeps playing. The button selection stays on this phone.

Android decides which player receives Bluetooth media commands. A hold works here only if the device sends a standard play/pause hold. [Spotify Tap](https://www.ray-ban.com/uk/c/frequently-asked-questions-ray-ban-meta-smart-glasses) belongs to Meta’s gesture settings. Simply Sound can’t claim that shortcut, become Meta’s default music provider or [launch from a physical button outside a session](https://github.com/meta/meta-wearables-dat-android/issues/153). **Pin Resume music** provides a separate home screen shortcut to resume your queue.

## Connect through Meta AI

This experimental option requires an ARM64 phone on Android 10 or later, compatible glasses and access to Meta Wearables Developer Mode. The [Android SDK](https://github.com/meta/meta-wearables-dat-android) needs the [Inputs capability](https://github.com/meta/meta-wearables-dat-android/blob/main/plugins/mwdat-android/skills/inputs/SKILL.md) for button events.

**Using Dotcha or another developer app?** [Meta AI allows one Developer Mode app at a time](https://github.com/meta/meta-wearables-dat-android/issues/197#issuecomment-6026172825). Approving Simply Sound may replace its access. The Bluetooth option above leaves that registration alone.

1. Pair your glasses in Meta AI. Complete [Meta’s developer setup](https://wearables.developer.meta.com/docs/develop/) for the same account. In Meta AI, open **App info**, tap **App version** five times and enable **Developer Mode**.
2. In Simply Sound choose **Connect Meta AI → Continue in Meta AI**. Grant Nearby devices and confirm the app in Meta AI. Bluetooth connection alone will never show as a Meta registration.
3. Put on your glasses, select them for audio and tap **Set up remote → Start remote**. If prompted, choose the Bluetooth output and then start the remote.
4. Wait for **Hold the capture button**. Hold the physical capture button to resume music. Hold it again during playback to move to another playlist. During this session the capture button is used by the remote. Other capture presses do nothing in Simply Sound.
5. Choose **Stop remote** to release the button. Taking off the glasses, disconnecting, signing out or pausing music for two minutes ends the session. A new session requires you to start it. Use the gear on the card to disconnect the app from Meta AI.

There is no always-on button listener, microphone or camera permission. Android’s existing music playback service handles playback. Meta’s SDK registers an on-demand service for the connection. Access depends on the firmware and whether Meta grants the capability.

## Testing and voice launches

The GitHub APK uses development registration. Voice launch is disabled. A separate [Meta testing release for Voice Invocations](https://github.com/meta/meta-wearables-dat-android/blob/main/plugins/mwdat-android/skills/voice-invocations/SKILL.md) requires the app listing, package, signing identity, capability and testers to be configured in Wearables Developer Center. Use the matching `mwdat_application_id` and `mwdat_client_token` Gradle properties outside the repository. After a validated voice intent, the beta build waits for the SDK launch action before requesting playback. The stream closes after 15 seconds of inactivity. This does not enable Spotify Tap.

The SDK is Meta Wearables DAT 1.2.0, with core and inputs in the app and MockDeviceKit in debug only. See the [Meta developer terms](https://wearables.developer.meta.com/terms). The Windows tests exercise registration and event filtering separately. The full simulated pairing test, `MetaDeviceTest`, needs an ARM64 Android test device because pairing loads Meta’s native libraries. Verify the real hardware separately, including pausing, switching output and returning the capture button to normal operation.
