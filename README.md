<img src="docs/images/readme-banner.png" alt="Simply Sound for Android with Home, Now Playing and Library" width="100%">

# Simply Sound for Android

Stream music from your own server, download albums for offline listening and build playlists with friends. Simply Sound pairs a compact Android player with [Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server).

**[Download the latest APK](https://github.com/JNathan34/Simply-Sound/releases/latest)** · **[Connect your server](#connect-your-server)** · **[Build from source](#build)**

## Inside the app

<p align="center">
  <a href="docs/images/home-groove.png"><img src="docs/images/home-groove.png" width="24%" alt="Home with recently added albums and listening shortcuts"></a>
  <a href="docs/images/library.png"><img src="docs/images/library.png" width="24%" alt="Library with album artwork and the mini-player"></a>
  <a href="docs/images/playlist.png"><img src="docs/images/playlist.png" width="24%" alt="Banger playlist with a four-cover collage"></a>
  <a href="docs/images/player.png"><img src="docs/images/player.png" width="24%" alt="Now Playing with colours from the album cover"></a>
</p>

*Android UI captures using artwork and track metadata from a self-hosted library. Playback, rooms, DJ chats and playlist examples are staged. Cover art belongs to the respective rights holders.*

## Connect your server

Enter your server address on first launch. **Connect** opens the email and password form directly. The app remembers an HTTPS server after a successful connection. Choose **Use another server** to switch.

**[Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server)** adds account requests. Choose [**Sign up**](docs/images/signup.png), enter an email address and username, then tap **Next**. [Type your password twice](docs/images/signup-password.png) and choose **Send code**. Enter the [six-digit code](docs/images/signup-code.png) from your email. The owner reviews requests in the web dashboard under **Settings → Users → Access requests**. After approval, choose **Log in** and use your email address and password.

### Account details

Open [**Settings → Account**](docs/images/account-details.png) to edit your display name, username, email and optional date of birth. Type eight digits in day, month, year order and the app adds the slashes. Username fields accept pasted handles and remove the leading @. Your profile still shows @ before your username. Only your display name and username appear on your social profile. Adding or changing an email requires your current password.

Already have a username but no email? Select **No email yet? Use username** at login. Simply Sound prompts you to add an email for sign-in and password recovery. Tap **Later** to continue for this session. Account settings require Simply Sound Server 1bd8f6b6 or newer.

## On your phone

- **Home** opens on All. Swipe left or right to move between All, Music, Podcasts and Audiobooks, or tap a tab to jump straight there. Jump back in puts the two playlists you played most recently first, then your recent songs. Recent albums fill unused playlist slots. Only your own playback history appears here.
  - **Trending now** shows the Deezer global chart when available. Tap a song to open its catalogue details. **Your top songs this week** ranks your own plays over the last seven days. Tap a track to play from that position in the list.
  - **Discover** opens artist profiles, **Similar tracks** starts a search from a song you choose, and **Your shows** opens subscribed podcasts. Pull down to refresh the chart and shows.
- **Audiobooks** uses synced albums with an Audiobooks folder in their path or an included .m4b file. You can also name a playlist Audiobooks to find it here. The app can only show files your server indexes.
- **Library** has five tabs. Tap the heart for Liked songs in the order you liked them, newest first. Each tab remembers where you scrolled. Use + to create a playlist and choose songs, or open a song’s menu to add it to a playlist you can edit. Albums, artists and playlists use compact rows by default and keep your saved layout and sort order.
- **Animated banners** are available under Edit profile. Tap the banner pencil, choose a GIF, drag or zoom and tap Use GIF, then Save. GIFs loop on your profile and in the drawer. The server accepts up to 8 MiB, 180 frames, 2,048 pixels per side, 2 megapixels per frame and 60 megapixels in total. Photos still work as before.
- **Side menu** opens from your profile picture or a short swipe inward from the left edge. Start just inside Android’s Back gesture area. Rows that fit on screen let the swipe through. Scrollable carousels, track actions and the mini-player keep their own swipes.
- **App name and icon** in Settings → Appearance offers seven Simply Sound icons with Simply Sound, Sound or Music as the app-drawer label, plus the existing Spotify option. Custom names and cropped photos use a separate pinned shortcut on supported Android home screens. The cropped icon stays on the phone. Android keeps the installed package name unchanged. The Spotify style uses a green disc on black. With Spotify installed, reopen this setting to pin an optional home screen shortcut. It checks the installed Spotify launcher icon locally when Simply Sound opens and periodically in the background. The app drawer uses the packaged artwork. Launchers can badge shortcuts or apply a theme. The app, sign-in and updates stay separate from Spotify. The optional mark comes from [Spotify’s brand assets](https://newsroom.spotify.com/media-kit/logo-and-brand-assets/).
- **App scale** in Settings → Appearance resizes the interface from 75% to 125% without changing theme colours. New listeners start at 100%. A previous Groove selection starts at 75%.
- **Downloads** default to 10 GB. New libraries use `Android/media/uk.plexpoint.puffdeck/Simply Sound`. Existing folders and explicitly selected limits are preserved. Choose a different parent folder under Settings → Downloads.
- **Add to queue** is always available in a song’s menu. Swiping right on a song is off by default so you can swipe between pages. Turn it on under [**Settings → Playback → Swipe to add to queue**](docs/images/playback.png). The choice follows your account.
- **Mini-player** lets you swipe left for the next track or right for the previous one. Tap the device icon to choose an output, or tap the title to open Now Playing. After a restart the player restores the saved queue paused. If the queue is missing, it looks for the last counted song in this pairing’s local library.
- **AI DJ** in the profile drawer uses your ChatGPT sign-in and Codex allowance. Ask a music question, type a follow-up or tap a suggested reply. Use the music note to attach up to six library songs, or paste a link copied from the same Simply Sound server. Tap a library card to play it. [Preview a staged DJ chat](docs/images/dj-chat.png).
  - [Connect ChatGPT](docs/images/dj-connect.png) copies the one-time code and opens OpenAI. Enable device code login in ChatGPT security settings, then paste the code on OpenAI’s page. Use a trusted [Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server#personal-ai-dj) because it holds the login for this phone and stores your chats.
  - Tap the [microphone](docs/images/dj-listening.png) to dictate, then tap Stop to review the text or × to discard the recording. Tap Send when ready. Android handles recognition and may process speech online. Simply Sound sends the DJ your message text when you send it. The compact player sits above the composer while you chat.
  - Choose **Settings → AI → DJ name** to give your DJ a name or restore the default. The name follows your account across chats and is available with listening history off. Requires [server 4456e2ad](https://github.com/JNathan34/Simply-Sound-Server/commit/4456e2ad) or later.
  - Open [**Settings → AI**](docs/images/dj-settings.png) to manage listening history, liked songs, suggested replies and your ChatGPT connection. If you left during sign-in, tap **Connect ChatGPT** again to resume. The clock in AI DJ opens [Previous chats](docs/images/dj-history.png) to start, resume or delete conversations. Chats and drafts save to your account from Android 0.10.45 with [server 21af2d84](https://github.com/JNathan34/Simply-Sound-Server/commit/21af2d84) or later. Disconnecting ChatGPT leaves saved chats available to read.
  - For a mix of up to 100 songs, choose Library only, Liked songs or Allow downloads. Review the mix, refine it in chat and confirm before saving.
- **Playback mode** follows you across playlists, albums, Liked Songs, artists, Now Playing, the widget and the notification Shuffle shortcut. Tap once to shuffle, again to loop the current song and once more to play in order. A filled circle and dot mark the active mode in the app. Switching keeps your position, even while paused.
- **Now Playing** has a three-dot menu that includes a sleep timer, music sharing, lyrics, queue, audio output and Start a Jam for library songs. Scroll the hours, minutes and seconds wheels to choose when playback pauses.
- **[Settings → Devices](docs/images/devices.png)** groups glasses controls, audio output and PC QR sign-in. [Meta AI setup](docs/glasses.md) explains optional beta voice launch. Bluetooth playback works without microphone access or a capture-button remote. Meta controls the Music shortcut and default apps.
- **Audio output** opens from either player. Choose a connected device or use Automatic to follow Android. The sheet shows where audio is playing when Android confirms a route. Icons use the device type and model name. If Android declines an app-only switch, Android 15+ can offer a second transfer for Bluetooth and phone audio. This changes system media output and only asks for Nearby devices when you choose that option. Android 14+ also provides a system picker fallback. Simply Sound does not discover separate Wi-Fi players or control Spotify Connect sessions.
- **Account sync** requires [Simply Sound Server with personal history](https://github.com/JNathan34/Simply-Sound-Server/commit/a662da23). Each account has its own recent items, play counts, queue, playback position and preferences. The app caches these for offline use and retries pending changes for their owner. Unlabelled offline reports from older builds are never assigned to the next login. Storage limits, cache size, network download policy and download folders are device settings. Offline selections are private to the account on each phone. Existing offline files with no owner are preserved, but you will need to select the collections again on the correct account.
- **Recents** reopens up to 24 recently played albums, artists, playlists and library views.
- **Listening stats** shows plays, estimated time, top songs and artists for seven days, thirty days or all time across your account. A library play counts after half the song or four minutes, whichever comes first. Time estimates use full durations of counted plays, including offline plays.

## Artist search

Search shows library matches first. Open **Artists** for more results, then tap a profile to browse songs, releases and similar artists. Tap a release for its tracklist, including songs outside the provider's main artist results. For a matching saved artist, **View in your library** takes you to your local collection.

In **Now Playing**, tap the artist under the song title to open their profile, even for songs you haven't saved. When a song lists several artists, choose one from the menu.

Discovery uses the server's existing Finder endpoints and depends on catalogue availability. Your synced library remains searchable offline.

## Playlists

Paste a Spotify, YouTube Music or direct Deezer album or playlist link into Search to preview its artwork. Simply Sound Server 38bbb885 or newer includes original Spotify and YouTube Music playlist artwork in link previews. Keep playlist cover saving enabled on your server to retain those pictures after import.

Open a playlist and tap **⋮ → Edit playlist** to change the title, choose a photo or restore the automatic artwork. Imported playlists use their original cover when available. The fallback collage uses up to four different albums. **Start a Jam** opens a listening room with the playlist. Tap **Share** to send a text track list or give selected listeners on the same server access to the playlist.

Title, photo and access changes require a recent [Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server) and owner or administrator permissions. A display title leaves the original playlist file and offline references in place.

## Theme studio

Open [**Settings → Appearance → Theme studio**](docs/images/theme-studio.png). Pick a preset or start with your current look. The sample player previews your edits with the [Espresso single cover by Sabrina Carpenter](https://music.apple.com/us/album/espresso-single/1744253545). **Save look** names a favourite and **Apply** syncs your personal settings with the server. **Reset** restores the base appearance without deleting named looks.

- **Colours** adjusts the accent, detail, canvas and cards. Use the picker or six-digit hex colours. Tones adapt to keep text readable. A custom canvas sets light or dark mode. Choose Auto on the canvas to return to the normal light and dark controls.
- **Background** (Scene on smaller screens) offers solid colour, a gradient, aurora, waves and stars. Tap **Import** for a photo, GIF or animated WebP (Android 9 or later for WebP). Animated images can be up to 16 MB and 6 megapixels. Use **Play animation** to pause imported animations. Battery saver and disabled system animations suspend motion.
- **Style** adjusts text size and corner rounding. Turn off Album colours to carry the theme into Now Playing. Menus such as Audio output and the sleep timer always use your app colours.
- **Share look** opens the same menu as a song. Send a code to a friend or another app, or choose **Copy code**. Tap a look in chat to copy it, then paste it into **Import code** to preview it. Personal images stay on the device and become a solid background when shared.

## Notification controls

Open [**Settings → Playback → Notification controls**](docs/images/notification-controls.png). Tap either end of the preview to choose Shuffle, Like song, Repeat song or None, then tap Save. The defaults are Shuffle on the left and Like song on the right. Android controls how many buttons appear and may reposition a single extra. Like is available for songs only.

Previous, Play/Pause and Next stay in the middle. Tapping Next on the last song starts the queue again. The queue still ends normally when repeat is off.

## Home screen widget

Long-press your home screen and select **Widgets → Simply Sound → Now playing**. After placing it, long-press the widget and drag the handles horizontally or vertically. You can add several copies at different sizes.

| Single row | Expanded player |
| --- | --- |
| <img src="docs/images/widget-compact.png" width="332" alt="Internet baby (interlude) in a single row with previous, pause and next controls"> | <img src="docs/images/widget-expanded.png" width="332" alt="Internet baby (interlude) with five playable album covers"> |

The smallest size has a play or pause button. As you make more room, the player adds cover art, track details and skip controls. Wide layouts can also show playback mode and a heart for library songs. Tap the title or main artwork to open Now Playing.

Large layouts show up to six other albums with artwork cached on this device. Recently played albums come first, followed by recent additions. Tap a cover to play that album from the first track, or in shuffled order when Shuffle is on. The colours follow the current cover.

## Share music

Tap **Share** in Now Playing, the song menu or a collection. Search by name or username, select a friend and confirm with **Send**. The row only appears when you have confirmed friends and puts recent chats first. Sending your playlist to a friend grants them access while keeping existing listeners.

**Copy link** and external apps leave permissions unchanged. Library links require access to your Simply Sound server. Update the web player to version 3002459d or later to open individual song links. WhatsApp and Snapchat come first when installed. If Snapchat cannot accept text directly, Simply Sound copies the link and opens Snapchat.

## Listen together

**Profiles, Friends and Rooms** are built into [Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server). Update the server as well as the app. Keep authentication on and route `/api/puffdeck` to the main server. No separate companion or admin role is needed. Solo playback still works on upstream servers.

- Tap your name in the drawer, then **Edit profile**. Use the pencils on your photo and banner to crop and zoom, change your name and bio, and pin up to three songs. Move songs up to change the order, then tap **Save**. Visitors can play pins available in their library.
- Tap your profile totals for distinct songs, artists, plays and estimated listening time. The estimate adds track lengths for recorded plays. **Share listening stats** is off by default and only shares totals with accepted friends. Three pins and stats require Simply Sound Server b9e35d67 or later.
- In [**Friends**](docs/images/friends.png), tap the person with a plus in the top right and type a username, with or without @. Search shows matching usernames, display names and thumbnails on your server. Tap a friend for their profile or the chat bubble for your conversation. Only accepted friends can view your full profile or send messages.
- In a chat, type text or emoji, or tap **+** for a photo, GIF, MP4 video or library song. Files are sent as originals (20 MiB each, 256 MiB total per sender). Hold a message you sent to remove it. Removing a friend clears your conversation for both people. Messages are stored on your server without end-to-end encryption. New messages refresh while Friends or a chat is open.
- Chat and username search require Simply Sound Server 87e17fe3 or newer. Existing friends and shared songs carry over.
- Choose **Rooms** → **Start a room**, or **Start a Jam** in Now Playing. Tap **Invite friends** to invite accepted friends or cancel a pending invitation. Only the host can invite people. Friends can **Join** or **Decline** in the app. Dismissed invitations stay under **Rooms** while active. Both phones need v0.10.43 or later and [Simply Sound Server with invitations](https://github.com/JNathan34/Simply-Sound-Server/commit/190c6e6c) or later.
- The host controls playback from the [room player](docs/images/rooms.png). Tap the artwork for Now Playing or the profile photos to see who’s listening. Scroll down to see the queue. Open a song’s menu and choose **Add to queue** to play it later. Each guest needs access to the same music. Sync is approximate and can drift on slow connections.

## Install and update

[Get the latest signed Simply Sound APK](https://github.com/JNathan34/Simply-Sound/releases/latest). If you have Puffdeck, install this APK over it once. Keep the existing installation to retain your data. The original package ID and signing certificate are unchanged. New users can sign in to Simply Sound Server after installing.

Open [**Settings**](docs/images/settings.png) → **Updates → Version log** for short release notes. Your installed version opens first. Tap any older version to see its changes and fixes. The log is available offline.

With automatic updates enabled, Simply Sound quietly checks GitHub for a new stable release each time you open or return to the app. The foreground check only requests release details. Choose **Download** to fetch the APK or **Later** to dismiss the offer for this visit. After an upgrade, a one-time [**What’s new** card](docs/images/whats-new.png) uses the notes bundled with the installed version, even offline. You can revisit the version log under Updates.

The background updater also checks roughly every 12 hours on unmetered networks. It verifies the size, SHA-256 digest, app ID, version and signing certificate. Android 12 and newer can install eligible self-updates automatically while the app is in the background and no music is playing. Android may require one-time permission or confirmation. Open **Settings → Updates** to check immediately, install a pending update or turn off automatic updates. A manual check can use mobile data.

### Publishing an update

Increase both `versionCode` and `versionName`. Add the new version at the top of [VersionLog.kt](app/src/main/kotlin/com/henriquesebastiao/downtify/feature/about/VersionLog.kt) with a brief summary of additions, improvements or fixes. Build a signed release with the same private key, and publish a stable GitHub release tagged `v<versionName>` with one `Simply-Sound-<versionCode>.apk` asset. For example, version 0.10.17 uses `v0.10.17` and `Simply-Sound-36.apk`. The updater follows GitHub’s latest release and ignores prereleases and older version codes. The optional release workflow needs the four signing secrets documented in [release.yml](.github/workflows/release.yml).

## Build

Use JDK 17 and Android SDK platform 37. Run `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows. The APK lands in `app/build/outputs/apk/debug/`. Debug builds use a separate application ID and skip the release updater.

Open the app, select your server and sign in with email and password. See the [original project notes](docs/UPSTREAM.md) for server compatibility and Android Auto.

## Origin and licence

Modified by JNathan34 on 1 January 2027 from [downtify-android at 3a1b633](https://github.com/henriquesebastiao/downtify-android/tree/3a1b6335dc59a388223c7378293cdbb5ce7263ae). Changes include the Android skin, navigation, profile photos, player tools, listening history and optional social companion. Original copyright notices and commit history are preserved. Distributed under [GPL-3.0](LICENSE), without warranty.

Simply Sound is an independent community fork, unaffiliated with Spotify or the upstream maintainers.
