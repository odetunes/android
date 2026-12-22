<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="">

# Ode Tunes for Android

Play the music on your phone. No internet, no ads, no tracking.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_albums.png" width="24%" alt="Albums">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_sections.png" width="24%" alt="Saved parts of a song">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_lyrics.png" width="24%" alt="Lyrics">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8_widgets.png" width="24%" alt="Widgets">
</p>
<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_light-album.png" width="24%" alt="Light theme">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_equalizer.png" width="24%" alt="Equalizer">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6_settings.png" width="24%" alt="Playback settings">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7_playlists.png" width="24%" alt="Playlists">
</p>

## Why Ode Tunes

- **Private, and you can check it:** no internet permission, so nothing can leave your phone, and Android shows this on the app's info page. Choose folders instead of music access, and it sees nothing else.
- **Private on screen too:** hide the song from the lock screen, notification, car and watch, and keep hidden songs behind your screen lock.
- **Plays what others skip:** APE, WavPack and DTS, albums kept as one file with a cue sheet, and music in folders Android doesn't list.
- **Learn any part of a song:** repeat a part with A-B, save parts by name to come back to, or save one as its own audio file. Made for learning songs and practising.
- **Sound that follows your headphones:** the equalizer remembers its settings for each pair of headphones and each speaker.
- **Free for good:** open source under GPL-3.0. No ads, no accounts, no paid version.

## Features

- Songs, albums, artists, folders and playlists, with sort and search
- Music from folders you pick, for files Android doesn't list, or from those folders alone, without music access
- Select several at once to play, queue, add to a playlist, favourite or delete them together
- Hide songs, and protect hidden songs with your screen lock
- Keep what you're playing private: the lock screen and notification can show just "Ode Tunes" while the phone is locked, or always
- 10-band equalizer, remembered for each speaker or headphones
- Crossfade, no gaps between songs, skip silence and volume levelling (ReplayGain)
- Speed and pitch
- A-B repeat, and named parts of songs saved to play again or as a new audio file
- Synced or plain lyrics, from .lrc files or the song's tags
- Home-screen widgets, lock-screen controls and Android Auto
- Plays MP3, AAC, FLAC, Opus, Vorbis and WAV, plus ALAC, AC-3, E-AC-3, DTS, APE and WavPack
- Albums kept as one file with a cue sheet show as separate tracks
- Back up and restore playlists, favourites, history and settings
- 16 languages, right-to-left layouts, screen readers and large text

## Download

Download the APK from the [Releases](https://github.com/odetunes/android/releases) page. F-Droid will follow.

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.odetunes.android%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fodetunes%2Fandroid%22%2C%22author%22%3A%22odetunes%22%2C%22name%22%3A%22Ode%20Tunes%22%7D"><img src="docs/badges/get-it-on-obtainium.png" width="200" alt="Get it on Obtainium"></a>

Obtainium installs it from GitHub and keeps it updated.

### Google Play (testing)

Ode Tunes is being tested on Google Play before its public release there. To join:

1. Join the [Ode Tunes Testers](https://groups.google.com/g/odetunes-testers) group with your Google account.
2. Open the [testing page](https://play.google.com/apps/testing/io.github.odetunes.android) and tap **Become a tester**.
3. Install Ode Tunes from Google Play. Updates come through Play like any app.

Found a problem? [Open an issue](https://github.com/odetunes/android/issues).

## Privacy

The app has no internet permission, so nothing can leave your phone. Read the [privacy policy](https://odetunes.github.io/privacy/).

## Translate

Ode Tunes is translated on [Weblate](https://hosted.weblate.org/engage/odetunes/). Add a language, or fix a word in one, from your browser; no code or GitHub account needed.

<a href="https://hosted.weblate.org/engage/odetunes/"><img src="https://hosted.weblate.org/widget/odetunes/multi-auto.svg" alt="Translation status"></a>

## Building

You need Android Studio (or JDK 17 or newer) on macOS or Linux.

```sh
git clone --recurse-submodules https://github.com/odetunes/android.git
cd android
./gradlew assembleRelease
```

The first build compiles FFmpeg's audio decoders from source, which takes several minutes. See [decoder-ffmpeg/README.md](decoder-ffmpeg/README.md). Release builds come out unsigned unless you add a `keystore.properties` file (see `app/build.gradle.kts`).

## Acknowledgements

Ode Tunes is made by one developer, [Krishna](https://github.com/jkrishna31), a web engineer by trade. Android and Kotlin were new ground, so the app was built with the help of [Claude](https://claude.com), Anthropic's AI assistant, as a coding partner for that side. Every feature was designed, reviewed and tested on real devices by Krishna.

## License

[GPL-3.0](LICENSE). FFmpeg is LGPL-2.1-or-later. The app's Open source licenses screen lists every library it uses.
