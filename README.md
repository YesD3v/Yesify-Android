# Yesify for Android

> **Yesify is now [Yield](https://yesd3v.github.io/yield/)**, a new app made from scratch. This is Yesify's last version: open it, and it
> offers to get Yield and to take everything of yours along: liked songs, playlists, imports, downloads, history and settings. Yesify itself
> goes on working as it is, without further updates.

The Yesify music player on your phone: YouTube Music's whole catalogue with no account and no ads, in a dark liquid-glass look. It's the Android version of [Yesify for Windows](https://github.com/YesD3v/Yesify-Desktop-App).

**[Download the latest Yesify.apk](https://github.com/YesD3v/Yesify-Android/releases/latest)**, open it on your phone and allow the install. From then on, Yesify updates itself.

## What it does

- **Home** with your stats, Daily Mixes, your top artists and picks from YouTube Music; **Explore**, **Radio** and **Search**.
- **Now Playing** with synced lyrics that light up word by word, the queue, shuffle and repeat.
- **Library**: Liked Songs, saved albums, playlists and artists, and what you've played.
- **Your own playlists** of songs, radios, albums, artists and other playlists: hold anything down and choose **Add to playlist**.
- **Import from Spotify**: paste (or share to Yesify) a public playlist, album or song link. It runs in the background and notifies you when it's done.
- **Downloads**: save songs, albums or playlists to listen offline.
- Background playback with lock screen and notification controls.
- **Leads to Yield**: finds it, checks that it's the real one (same key, right checksum), and hands your library over once you confirm.

## Building

Android Studio (or JDK 21+ and the Android SDK), then:

```
gradlew assembleRelease
```

Builds are signed with the key named in `keystore.properties` (not in the repository). Without it they're signed with your debug key, and won't install over the released app.

Requires Android 8.0 or newer.

## License

Copyright (C) 2026 YesD3v.

Yesify for Android is free software under the **GNU General Public License, version 3 only** ([LICENSE](LICENSE)), with
additional terms that [NOTICE.md](NOTICE.md) spells out. It comes with **no warranty**.

You may use, change and share it. If you share it, or anything built from it, you must:

- share the complete source code under this same license;
- keep the copyright notices and credit YesD3v;
- say what you changed, and give it **another name and icon**: "Yesify" and its logo aren't part of the license.

The libraries Yesify uses are credited in [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt).

Yesify isn't affiliated with Spotify, YouTube, Google, Discord or any other company, and hosts no music,
lyrics or artwork. You're responsible for how you use it.
