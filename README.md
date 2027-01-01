# Puffdeck

A Spotify-inspired Android client for self-hosted [Downtify](https://github.com/henriquesebastiao/downtify) libraries. Built from [Henrique Sebastião’s Downtify Android](https://github.com/henriquesebastiao/downtify-android) with a compact home screen, rounded Material controls and shared listening.

<p align="center">
  <img src="docs/images/drawer.png" width="30%" alt="Puffdeck profile drawer">
  <img src="docs/images/player.png" width="30%" alt="Now Playing with audio output and sleep timer">
  <img src="docs/images/stats.png" width="30%" alt="Listening stats with ranked artists and songs">
</p>

*Android component previews with sample data.*

## On your phone

- **Groove** brings charcoal surfaces, mint highlights and compact type. Turn it on under Settings → Appearance. The docked navigation and pill player also work in the standard theme.
- **Now Playing** puts audio output and the sleep timer below the playback controls. Pick a preset or enter 1–1440 minutes. Android 14 and later provide the system output picker, with Bluetooth settings as a fallback.
- **Recents** reopens up to 24 recently played albums, artists, playlists and library views.
- **Listening stats** shows plays, estimated time, top songs and artists for seven days, thirty days or all time on this pairing. A library play counts after half the song or four minutes, whichever comes first. Time estimates use full durations of counted plays, including offline plays.

## Listen together

**Friends** and **Rooms** need the [self-hosted companion](companion/README.md) behind the same hostname as Downtify. The companion uses existing Downtify accounts. The Android client works independently for solo playback.

Exchange friend codes to share songs. To listen together, play a song and open Profile → Rooms → Start a room. Guests enter the code to follow playback and request songs. The host controls the queue. Each guest needs access to the same music on that server. Sync is approximate and can drift on slow connections.

## Build

Use JDK 17 and Android SDK platform 37. Run `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows. The APK lands in `app/build/outputs/apk/debug/`. This build uses the upstream debug application ID and can update a matching debug installation signed with the same key.

Open the app, select your server and sign in or pair with a code. See the [original project notes](docs/UPSTREAM.md) for server compatibility and Android Auto.

## Origin and licence

Modified by JNathan34 on 1 January 2027 from [downtify-android at 3a1b633](https://github.com/henriquesebastiao/downtify-android/tree/3a1b6335dc59a388223c7378293cdbb5ce7263ae). Changes include the Android skin, navigation, profile photos, player tools, listening history and optional social companion. Original copyright notices and commit history are preserved. Distributed under [GPL-3.0](LICENSE), without warranty.

Puffdeck is an independent community fork, unaffiliated with Spotify or the upstream maintainers.
