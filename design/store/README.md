# Store screenshots

How the screenshots in `fastlane/metadata/android/en-US/images/phoneScreenshots/`
were made. Every song, cover, lyric and wallpaper here is original, so the
screenshots carry no copyrighted content.

## Needs

- Python 3
- [lame](https://lame.sourceforge.io/) (MP3 encoder): `brew install lame`
- [Inkscape](https://inkscape.org/) at `/Applications/Inkscape.app` (covers, captions)
- `sips` (comes with macOS): converts the covers to JPEG
- Roboto (the phone's default font) for the captions. Either install it, or put
  `Roboto-Regular.ttf` and `Roboto-Medium.ttf` in a folder and point Inkscape at it
  with a `fonts.conf` that lists that folder, through `FONTCONFIG_FILE=/path/fonts.conf`.

## Steps

1. **Songs.** `python3 make_music.py OUT` writes 30 songs in 6 albums to
   `OUT/Music/<Artist>/<Album>/`, tagged with title, artist, album, track, year,
   genre and cover (`covers/`), and four with synced lyrics (`lyrics/`). Copy `OUT/Music`
   to the phone's `Music` folder, then have Android read their tags:
   `adb shell content call --uri content://media --method scan_volume --arg external_primary`
   (files pushed with `adb push` are otherwise listed without their tags, and the app
   skips them).
2. **Wallpaper.** Export `wallpaper.svg` to PNG and set it as the home screen wallpaper.
3. **Playlists and play counts.** In the app, make a backup (Settings > Back up),
   copy it here, and run `python3 make_backup.py backup.json showcase.json`. It
   keeps the backup's settings and adds 5 playlists, 8 favourites, play counts,
   4 saved parts of songs and 3 equalizer presets for the songs above. Restore
   `showcase.json` in the app. The debug build (`.debug`) keeps its own data, so it
   can hold the showcase without touching your own library.
4. **Screens.** Take the screenshots at 1080 x 2400, named as in `SHOTS` in
   `compose.py` (`albums.png`, `sections.png`, ...). Use the system's demo mode for a
   clean status bar. Vary the settings across them so each shows something new:
   light and dark, the compact bar, the card player, every widget shape.
5. **Frames.** `python3 compose.py RAW_DIR OUT_DIR` puts each screen under its
   caption on a 1080 x 1920 frame (Play allows at most 2:1), as RGB PNG.
