# Music on Meta glasses

Open **Settings → Devices**. The card shows the Meta AI connection separately from Bluetooth audio. Use **Audio output** to check where music will play.

<img src="images/devices.png" alt="Devices with Connect Meta AI, Bluetooth controls, output and PC sign-in" width="300">

## Connect once

Wearables features require compatible glasses and firmware, the Meta AI app and an ARM64 Android phone running Android 10 or later. The [Device Access Toolkit](https://github.com/meta/meta-wearables-dat-android) voice features are experimental and depend on Meta’s availability for your device.

| Installed build | Before connecting |
| --- | --- |
| GitHub release | Use [Developer Mode](https://wearables.developer.meta.com/docs/develop/dat/getting-started-toolkit/). In Meta AI, open **App info**, tap **App version** five times and enable Developer Mode. Simply Sound appears under **Developer mode apps**. |
| Signed Meta test build | Accept the [private Beta invitation](https://wearables.developer.meta.com/docs/develop/dat/set-up-release-channels/) with the Meta account paired to the glasses. Turn off Developer Mode. Disconnect any previous development registration and reconnect. Check for **Simply Sound · Beta** in Meta AI. |

In Simply Sound, choose **Connect Meta AI → Continue in Meta AI**. Allow Nearby devices and confirm in Meta AI. For a test build, a connection request that begins in Meta AI can also be confirmed in Simply Sound.

[Meta AI allows one Developer Mode app at a time](https://github.com/meta/meta-wearables-dat-android/issues/197#issuecomment-6026172825). Approving Simply Sound in Developer Mode may replace access for an app such as Dotcha. Ordinary Bluetooth playback works without registration.

## Launch from Meta AI

In the private beta, enable **Launch with Hey Meta** if offered in Meta AI. With your glasses selected for media and your library signed in, say **“Hey Meta, start Simply Sound.”** Meta can launch the app even when its process is closed. Opening the app normally leaves playback alone.

When Meta delivers a verified launch action, Simply Sound resumes the current queue. Repeat during playback to switch playlists. Favourites come first, followed by the other eligible playlists in alphabetical order. If there is no other playlist, the current queue keeps playing. A listening room or signed-out account prevents this action.

[Voice Invocation](https://github.com/meta/meta-wearables-dat-android/blob/main/plugins/mwdat-android/skills/voice-invocations/SKILL.md) requires Meta approval and a compatible test channel. Meta handles the spoken phrase. Simply Sound opens a short-lived stream for launch events only after a Meta intent. It does not request microphone access, record speech, take over the capture button or keep a background listener running. Installing a standard GitHub update replaces the private build.

## Music defaults and touch controls

The [Music touchpad hold and default provider](https://www.meta.com/help/ai-glasses/1809764829519902/) are controlled by Meta. Simply Sound cannot currently be selected as the default for Music, Podcasts or Radio. Registering a developer app does not enable those options. Named requests such as “Hey Meta, play my playlist” still go to a provider supported by Meta.

[Meta AI Connectors](https://dev.meta.ai/products/connectors) offers OAuth account linking and API actions in a limited developer preview. Its public documentation does not describe registering a default audio provider, receiving the Music hold gesture or launching a closed Android player. Simply Sound has no connector enabled.

Ordinary Bluetooth media controls work without Meta registration. Tap once to pause or resume, twice for next, three times for previous, or swipe to adjust volume. **Button controls** only remaps standard media buttons Android actually delivers to the app. Android chooses which player receives them.

## Building and testing

The GitHub APK uses Developer Mode identifiers. For a private test build use the matching `mwdat_application_id` and `mwdat_client_token` Gradle properties outside the repository. Match the Android package and public signing certificate in [Wearables Developer Center](https://wearables.developer.meta.com/docs/develop/dat/manage-projects/). Request Voice Invocation for the spoken name Simply Sound. Only the core toolkit is needed in release builds. Use the [1024 × 1024 PNG](images/simply-sound.png) for the product listing, assign the ready version to Beta and invite the wearer.

Unit tests cover registration, duplicate and timed-out launch actions, player selection and room safety. The Android test `MetaDeviceTest` uses the ARM64 Mock Device Kit to simulate launch without microphone or input permissions. Test with physical glasses separately, including a cold launch after closing the app, a second invocation during playback and an ordinary launcher tap.
