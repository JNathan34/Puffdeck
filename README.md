<img src="docs/images/simply-sound.png" width="96" alt="Simply Sound icon">

# Simply Sound

A Spotify-inspired Android client for self-hosted [Downtify](https://github.com/henriquesebastiao/downtify) libraries. Built from [Henrique Sebastião’s Downtify Android](https://github.com/henriquesebastiao/downtify-android) with a compact home screen, rounded Material controls and shared listening.

<p align="center">
  <img src="docs/images/home-groove.png" width="23%" alt="Home with All, Music, Podcasts and Audiobooks">
  <img src="docs/images/library.png" width="23%" alt="Library filters with the Liked songs heart">
  <img src="docs/images/player.png" width="23%" alt="Compact Now Playing controls">
  <img src="docs/images/options.png" width="23%" alt="Now Playing menu with Start a Jam and sleep timer">
</p>

*Android component previews with sample data.*

## Connect your server

Enter your server address on first launch or scan a pairing QR code. The app remembers an HTTPS server after a successful connection. Choose **Use another server** to switch.

**[Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server)** adds account requests. Choose **Sign up** and enter an email address, username and password. The owner reviews requests in the web dashboard under **Settings → Users → Access requests**. After approval, choose **Log in** and use your email or username. Existing Downtify servers still support their usual password or pairing flow.

<p align="center">
  <img src="docs/images/address.png" width="23%" alt="Server address and QR pairing">
  <img src="docs/images/welcome.png" width="23%" alt="Simply Sound welcome screen">
  <img src="docs/images/signup.png" width="23%" alt="Account request form">
  <img src="docs/images/pending.png" width="23%" alt="Pending approval">
</p>

## On your phone

- **Home** opens on All. Jump back in ranks two albums and four songs by counted plays on this pairing, filling any gaps with recent additions. Choose Music for albums, Podcasts for shows on supported servers, or Audiobooks for books. Discover stays in the All feed.
- **Audiobooks** uses synced albums with an Audiobooks folder in their path or an included .m4b file. You can also name a playlist Audiobooks to find it here. The app can only show files your server indexes.
- **Liked songs** opens from the round heart at the end of the Library filters on every tab.
- **[App name and icon](docs/images/launcher.png)** in Settings → Appearance selects the Simply Sound or Spotify launcher entry. Both open Simply Sound. The app, pairing and updates stay separate from Spotify. The optional mark comes from [Spotify’s brand assets](https://newsroom.spotify.com/media-kit/logo-and-brand-assets/).
- **Groove** brings charcoal surfaces, mint highlights and compact type. Turn it on under Settings → Appearance. The docked navigation and rounded mini-player also work in the standard theme.
- **Mini-player** lets you swipe left for the next track or right for the previous one. Tap the device icon to choose an output, or tap the title to open Now Playing. After a restart the player restores the saved queue paused. If the queue is missing, it looks for the last counted song in this pairing’s local library.
- **Now Playing** cycles through normal playback, shuffle and repeat one on the left. The three-dot menu includes a sleep timer, sharing the title and artist, lyrics, queue, audio output and Start a Jam for library songs. Scroll the hours, minutes and seconds wheels to choose when playback pauses.
- **[Audio output](docs/images/output.png)** opens from either player. Choose a connected device or use Automatic to follow Android. The sheet shows where audio is playing when Android confirms a route. Icons use the device type and model name. Simply Sound does not discover separate Wi-Fi players or control Spotify Connect sessions.
- **Recents** reopens up to 24 recently played albums, artists, playlists and library views.
- **Listening stats** shows plays, estimated time, top songs and artists for seven days, thirty days or all time on this pairing. A library play counts after half the song or four minutes, whichever comes first. Time estimates use full durations of counted plays, including offline plays.

## Listen together

**Friends** and **Rooms** need the [self-hosted companion](companion/README.md) behind the same hostname as Downtify. The companion uses existing Downtify accounts. The Android client works independently for solo playback.

Exchange friend codes to share songs. To listen together, play a song and choose Start a Jam in Now Playing or open Profile → Rooms → Start a room. Guests enter the code to follow playback and request songs. The host controls the queue. Each guest needs access to the same music on that server. Sync is approximate and can drift on slow connections.

## Install and update

[Get the latest signed Simply Sound APK](https://github.com/JNathan34/Simply-Sound/releases/latest). If you have Puffdeck, install this APK over it once. Keep the existing installation to retain your data. The original package ID and signing certificate are unchanged. New users can pair with their Downtify server after installing.

Simply Sound checks this repository’s stable releases roughly every 12 hours on unmetered networks. It verifies the size, SHA-256 digest, app ID, version and signing certificate. Android 12 and newer can install eligible self-updates automatically when no music is playing. Android may require one-time permission or confirmation. Open **Settings → About Simply Sound** to check immediately, install a pending update or turn off automatic updates. A manual check can use mobile data.

### Publishing an update

Increase both `versionCode` and `versionName`, build a signed release with the same private key, and publish a stable GitHub release tagged `v<versionName>` with one `Simply-Sound-<versionCode>.apk` asset. For example, version 0.9.1 uses `v0.9.1` and `Simply-Sound-18.apk`. The updater follows GitHub’s latest release and ignores prereleases and older version codes. The optional release workflow needs the four signing secrets documented in [release.yml](.github/workflows/release.yml).

## Build

Use JDK 17 and Android SDK platform 37. Run `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows. The APK lands in `app/build/outputs/apk/debug/`. Debug builds use a separate application ID and skip the release updater.

Open the app, select your server and sign in or pair with a code. See the [original project notes](docs/UPSTREAM.md) for server compatibility and Android Auto.

## Origin and licence

Modified by JNathan34 on 1 January 2027 from [downtify-android at 3a1b633](https://github.com/henriquesebastiao/downtify-android/tree/3a1b6335dc59a388223c7378293cdbb5ce7263ae). Changes include the Android skin, navigation, profile photos, player tools, listening history and optional social companion. Original copyright notices and commit history are preserved. Distributed under [GPL-3.0](LICENSE), without warranty.

Simply Sound is an independent community fork, unaffiliated with Spotify or the upstream maintainers.
