"""Makes the store-screenshot backup: playlists, favourites, play counts,
saved sections and equalizer presets for the songs make_music.py writes.

Usage: python3 make_backup.py BASE.json OUT.json
BASE.json is a backup saved from the app (Settings > Back up) on the phone
the screenshots are taken on, so its settings and folder rules are kept. The
result is restored there with Settings > Restore.
"""
import json, os, sys

from make_music import ALBUMS

HOUR = 3_600_000
DAY = 24 * HOUR

# Every list names songs by title (titles are unique across the albums).
PLAYLISTS = [  # (name, created days ago, songs)
    ("Morning Coffee", 20, ["Slow Bloom", "Low Tide", "Harbour Lights", "Homeward", "Tea at Dusk",
                            "Letters to June", "Salt and Cedar", "First Snow"]),
    ("Late Night Drive", 18, ["Night Drive", "Afterglow City", "Velvet Highway", "Midnight Signal", "Arcade Rain",
                              "Quiet Engines", "Afterhours Tram", "Last Call"]),
    ("Rainy Day", 12, ["First Rain", "Wet Leaves", "After the Storm", "Driftwood Hymn", "Glasshouse", "Blue Room",
                       "Rooftop Ballad"]),
    ("Deep Focus", 9, ["Clouds over the Hills", "Tea at Dusk", "First Rain", "Northern Windows", "Late Train Waltz",
                       "Silver Thread"]),
    ("Sunday Jazz", 4, ["Blue Room", "Late Train Waltz", "Smoke and Brass", "Rooftop Ballad", "Last Call"]),
]

# Newest first, two days apart.
FAVORITES = ["Paper Lanterns", "Afterglow City", "Low Tide", "Northern Windows", "Blue Room", "Night Drive",
             "First Rain", "The Lighthouse Keeper"]

# The most played were played today (hours ago), the rest a day apart from 11 days ago.
RECENT_PLAYS = [("Paper Lanterns", 42, 6), ("Afterglow City", 37, 2), ("Low Tide", 31, 8), ("Night Drive", 28, 4),
                ("Letters to June", 24, 12), ("Blue Room", 19, 10), ("Northern Windows", 17, 16),
                ("First Rain", 15, 14)]
OLDER_PLAYS = [("Midnight Signal", 13), ("Harbour Lights", 12), ("Slow Bloom", 11), ("Velvet Highway", 10),
               ("Tea at Dusk", 9), ("The Lighthouse Keeper", 8), ("Late Train Waltz", 7), ("Glasshouse", 6),
               ("Homeward", 5), ("Arcade Rain", 5), ("Silver Thread", 4), ("Salt and Cedar", 4), ("First Snow", 3),
               ("Rooftop Ballad", 3), ("Wet Leaves", 2), ("Quiet Engines", 2)]

# Named parts of songs (Sections in the player): (song, name, start s, end s, created days ago).
SECTIONS = [("Afterglow City", "Intro", 0, 24, 6), ("Afterglow City", "Chorus", 71, 118, 6),
            ("Afterglow City", "Synth solo", 162, 205, 3), ("Paper Lanterns", "Second verse", 64, 101, 2)]

EQ_PRESETS = [  # (name, preamp dB, 10 band gains dB, created days ago)
    ("Warm Vinyl", -2.0, [3.0, 2.5, 1.5, 0.5, 0.0, -0.5, -1.0, -1.5, -1.0, 0.0], 15),
    ("Night Bass", -3.0, [5.0, 4.0, 3.0, 1.5, 0.0, 0.0, 0.5, 1.0, 1.5, 2.0], 10),
    ("Clear Vocals", -1.0, [-1.0, -0.5, 0.0, 1.0, 2.5, 3.0, 2.5, 1.5, 1.0, 0.5], 5),
]


def song_paths():
    """title -> the path the app stores for the file make_music.py writes."""
    paths = {}
    for a in ALBUMS:
        for n, (title, _, _) in enumerate(a["songs"], 1):
            paths[title] = f"external_primary/Music/{a['artist']}/{a['album']}/{n:02d} {title}.mp3"
    return paths


def main(base_path, out_path):
    with open(base_path) as f:
        backup = json.load(f)
    if backup.get("format") != "ode-tunes-backup" or backup.get("version") != 1:
        sys.exit(f"{base_path} is not an Ode Tunes backup (version 1)")
    now = backup["createdAtMs"]

    paths = song_paths()
    ids = {title: f"s{i}" for i, title in enumerate(sorted(paths, key=paths.get))}
    backup["songs"] = [{"id": ids[t], "path": paths[t], "title": t} for t in sorted(paths, key=paths.get)]
    backup["playlists"] = [{"name": name, "createdAtMs": now - days * DAY, "songs": [ids[t] for t in songs]}
                           for name, days, songs in PLAYLISTS]
    backup["favorites"] = [{"song": ids[t], "atMs": now - 2 * (i + 1) * DAY} for i, t in enumerate(FAVORITES)]
    backup["plays"] = ([{"song": ids[t], "plays": n, "lastAtMs": now - hours * HOUR} for t, n, hours in RECENT_PLAYS] +
                       [{"song": ids[t], "plays": n, "lastAtMs": now - (11 + i) * DAY}
                        for i, (t, n) in enumerate(OLDER_PLAYS)])
    backup["sections"] = [{"song": ids[t], "name": name, "startMs": start * 1000, "endMs": end * 1000,
                           "createdAtMs": now - days * DAY} for t, name, start, end, days in SECTIONS]
    backup["eqPresets"] = [{"name": name, "preampDb": preamp, "gainsDb": ",".join(str(g) for g in gains),
                            "createdAtMs": now - days * DAY} for name, preamp, gains, days in EQ_PRESETS]

    with open(out_path, "w") as f:
        json.dump(backup, f, indent=2)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
