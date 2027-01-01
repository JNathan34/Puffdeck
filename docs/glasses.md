# Music on Meta glasses

Open **Settings → Devices**. The card shows the Meta AI connection separately from Bluetooth audio. Use **Audio output** to check where music will play.

<img src="images/devices.png" alt="Devices with Connect Meta AI, Bluetooth controls, output and PC sign-in" width="300">

## Connect once

Wearables features require compatible glasses and firmware, the Meta AI app and an ARM64 Android phone running Android 10 or later. The [Device Access Toolkit](https://github.com/meta/meta-wearables-dat-android) features below are experimental and depend on Meta’s availability for your device.

| Installed build | Before connecting |
| --- | --- |
| GitHub release | Use [Developer Mode](https://wearables.developer.meta.com/docs/develop/dat/getting-started-toolkit/). In Meta AI, open **App info**, tap **App version** five times and enable Developer Mode. Simply Sound appears under **Developer mode apps**. |
| Signed Meta test build | Accept the [private Beta invitation](https://wearables.developer.meta.com/docs/develop/dat/set-up-release-channels/) with the Meta account paired to the glasses. Turn off Developer Mode. Disconnect any previous development registration and reconnect. Check for **Simply Sound · Beta** in Meta AI. |

In Simply Sound, choose **Connect Meta AI → Continue in Meta AI**. Allow Nearby devices and confirm in Meta AI. For a test build, a connection request that begins in Meta AI can also be confirmed in Simply Sound.

[Meta AI allows one Developer Mode app at a time](https://github.com/meta/meta-wearables-dat-android/issues/197#issuecomment-6026172825). Approving Simply Sound in Developer Mode may replace access for an app such as Dotcha. Ordinary Bluetooth playback works without registration.

## Request music

1. Put on your glasses and select them as your phone’s media output.
2. In **Devices → Music controls**, tap **Request music** and approve the glasses microphone in Meta AI. Stop the optional capture remote first if it’s running.
3. Wait for the tone. Say “Play my playlist Road Trip”, “Play album Sunrise”, “Play music by [artist]” or “Play [title] by [artist]”. Use names from the signed-in account’s synced library.

[Speech recognition](https://wearables.developer.meta.com/docs/develop/dat/speech/) runs on the glasses. Simply Sound takes one final English request starting with “play” and stops listening after eight seconds at most. Tap **Cancel** to stop sooner. The app stores no recording or transcript. No phone microphone permission or always-on listener is used. If a name is ambiguous, include the type or artist. A missing match, sign-out or active listening room leaves the queue alone.

### Launch hands-free in the Meta beta

Enable **Launch with Hey Meta** for Simply Sound in Meta AI. In **Devices → Music controls**, enable **Listen after voice launch** once if you want to make a request after opening the app.

1. Say **“Hey Meta, start Simply Sound.”**
2. After the tone, say **“Play my playlist Road Trip.”**

With that switch off, opening Simply Sound keeps your queue and playback state. [Voice Invocation](https://wearables.developer.meta.com/docs/develop/dat/voice-invocations/) delivers a launch action. Meta handles the initial phrase. A separate [test-channel version and account](https://github.com/meta/meta-wearables-dat-android/discussions/209) are required. Installing a standard GitHub update replaces the test build.

## What the controls do

| Action | Result |
| --- | --- |
| Tap once, twice or three times | Play or pause, next, or previous with standard Bluetooth controls. |
| Swipe forward or back | Adjust volume. |
| Hold the temple touchpad with Music assigned | Meta chooses the linked service. Simply Sound cannot claim this shortcut. |
| Hold the physical capture button in a Simply Sound remote session | Resume the current queue or switch playlists if already playing. |

The public toolkit has no registration option for **Apps → Assign defaults → Music, Podcasts or Radio**. Meta handles direct “Hey Meta, play …” requests and the [linked-service shortcut](https://www.ray-ban.com/global/c/frequently-asked-questions-ray-ban-meta-smart-glasses). On displayless glasses, [Meta reserves a one-finger temple hold](https://wearables.developer.meta.com/docs/develop/dat/inputs/) during an app session. The app has no station directory.

## Optional capture button remote

Choose **Music controls → Capture button → Start remote**. If prompted, choose your glasses for audio. Wait for **Hold the capture button**. This takes over the physical camera button during the session. Other capture presses do nothing in Simply Sound. Choose **Stop remote** to release it. Taking off the glasses, disconnecting, signing out or pausing music for two minutes ends the session.

## Use Bluetooth buttons

1. Pair the glasses with your phone and choose **Button controls**. Select the Bluetooth name of your glasses.
2. Choose **Double tap** or **Triple tap**, then **Resume or switch playlist**. A single tap still controls play and pause.
3. Play music in Simply Sound through your glasses. Pause, then try the button you mapped. It resumes your queue. Repeat during playback to switch playlists.

The order is favourites first and then alphabetical. Empty lists, Liked songs and audiobooks are skipped. With no other playable list, the current queue keeps playing. The button selection stays on this phone.

Android decides which player receives Bluetooth media commands. A hold works here only if the device sends a standard play/pause hold. [Spotify Tap](https://www.ray-ban.com/uk/c/frequently-asked-questions-ray-ban-meta-smart-glasses) belongs to Meta’s gesture settings. Simply Sound can’t claim that shortcut, become Meta’s default music provider or [launch from a physical button outside a session](https://github.com/meta/meta-wearables-dat-android/issues/153). **Pin Resume music** provides a separate home screen shortcut to resume your queue.

## Building and testing

The GitHub APK uses Developer Mode identifiers. For a private test build, use the matching `mwdat_application_id` and `mwdat_client_token` Gradle properties outside the repository. Match the Android package and public signing certificate in [Wearables Developer Center](https://wearables.developer.meta.com/docs/develop/dat/manage-projects/). Configure Voice invocation, Speech and Inputs. Upload the [1024 × 1024 PNG](images/simply-sound.png) to both product listing icon slots before creating the version. Assign the Ready version to Beta, then invite the wearer. The Developer Mode row can look different from a versioned listing.

DAT 1.2.0 includes core, speech and inputs with MockDeviceKit in debug only. See [Meta’s developer terms](https://wearables.developer.meta.com/terms). Unit tests cover registration, launch acknowledgement, microphone timeouts, command matching and queue safety. The Android test `MetaDeviceTest` exercises the simulated button and speech sessions on ARM64. Verify physical pairing, cold launch, audio routing and touch separately.
