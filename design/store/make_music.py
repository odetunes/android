"""Makes the store-screenshot library: original songs (generated chords),
original cover art and original lyrics, tagged as MP3 with ID3v2.3.

Usage: python3 make_music.py OUT_DIR
Needs lame (MP3 encoder) and Inkscape (covers); sips converts covers to JPEG.
"""
import array, math, os, struct, subprocess, sys, wave

HERE = os.path.dirname(os.path.abspath(__file__))
INKSCAPE = "/Applications/Inkscape.app/Contents/MacOS/inkscape"
RATE = 44100

# name -> (semitones of the chord's notes above its root)
CHORD = {"maj": (0, 4, 7), "min": (0, 3, 7), "maj7": (0, 4, 7, 11), "min7": (0, 3, 7, 10), "dom7": (0, 4, 7, 10), "sus2": (0, 2, 7)}

# Progressions as (degree in semitones above the key, chord)
PROGRESSIONS = {
    "pop": [[(0, "maj"), (7, "maj"), (9, "min"), (5, "maj")], [(9, "min"), (5, "maj"), (0, "maj"), (7, "maj")],
            [(0, "maj"), (4, "min"), (5, "maj"), (7, "maj")], [(5, "maj"), (0, "maj"), (7, "maj"), (9, "min")]],
    "folk": [[(0, "maj"), (5, "maj"), (0, "maj"), (7, "maj")], [(0, "sus2"), (9, "min"), (5, "maj"), (7, "sus2")],
             [(9, "min"), (7, "maj"), (5, "maj"), (0, "maj")]],
    "ambient": [[(0, "maj7"), (5, "maj7")], [(0, "sus2"), (9, "min7"), (5, "maj7"), (7, "sus2")], [(9, "min7"), (5, "maj7")]],
    "synth": [[(9, "min"), (5, "maj"), (0, "maj"), (7, "maj")], [(9, "min"), (7, "maj"), (5, "maj"), (7, "maj")],
              [(0, "min"), (8, "maj"), (3, "maj"), (10, "maj")]],
    "jazz": [[(2, "min7"), (7, "dom7"), (0, "maj7"), (9, "min7")], [(0, "maj7"), (9, "min7"), (2, "min7"), (7, "dom7")],
             [(4, "min7"), (9, "dom7"), (2, "min7"), (7, "dom7")]],
}

ALBUMS = [
    dict(artist="Mira Solenne", album="Paper Lanterns", year=2025, genre="Dream Pop", cover="paper_lanterns",
         key=57, style="pop", beat=2.4, songs=[
            ("Paper Lanterns", "3:42", "paper_lanterns"), ("Slow Bloom", "3:18", None), ("Harbour Lights", "4:05", None),
            ("Letters to June", "3:51", "letters_to_june"), ("Silver Thread", "4:27", None)]),
    dict(artist="Mira Solenne", album="Northern Windows", year=2023, genre="Dream Pop", cover="northern_windows",
         key=62, style="pop", beat=2.8, songs=[
            ("Northern Windows", "4:12", None), ("First Snow", "3:36", None), ("Glasshouse", "3:59", None),
            ("Quiet Engines", "4:44", None), ("Afterhours Tram", "3:27", None)]),
    dict(artist="The Quiet Harbours", album="Low Tide Letters", year=2024, genre="Indie Folk", cover="low_tide_letters",
         key=55, style="folk", beat=2.2, songs=[
            ("Low Tide", "3:05", "low_tide"), ("Driftwood Hymn", "4:18", None), ("Salt and Cedar", "3:33", None),
            ("The Lighthouse Keeper", "5:02", None), ("Homeward", "3:47", None)]),
    dict(artist="Kavi Arunesh", album="Monsoon Hours", year=2025, genre="Ambient", cover="monsoon_hours",
         key=52, style="ambient", beat=4.0, songs=[
            ("First Rain", "5:10", None), ("Tea at Dusk", "4:36", None), ("Wet Leaves", "4:02", None),
            ("Clouds over the Hills", "5:24", None), ("After the Storm", "4:48", None)]),
    dict(artist="Neon Orchard", album="Afterglow City", year=2024, genre="Synthwave", cover="afterglow_city",
         key=60, style="synth", beat=1.8, songs=[
            ("Afterglow City", "4:21", "afterglow_city"), ("Night Drive", "3:58", None), ("Velvet Highway", "4:09", None),
            ("Arcade Rain", "3:44", None), ("Midnight Signal", "4:33", None)]),
    dict(artist="Elsa Varga Trio", album="Blue Room Sessions", year=2022, genre="Jazz", cover="blue_room_sessions",
         key=53, style="jazz", beat=2.6, songs=[
            ("Blue Room", "5:16", None), ("Late Train Waltz", "4:27", None), ("Smoke and Brass", "3:59", None),
            ("Rooftop Ballad", "5:41", None), ("Last Call", "4:14", None)]),
]


def freq(midi):
    return 440.0 * 2 ** ((midi - 69) / 12)


def chord_loop(key, progression, beat):
    """One pass of the progression, mono floats. Each chord fades in and out
    to silence, so the loop repeats without clicks."""
    n = int(beat * RATE)
    out = []
    for degree, kind in progression:
        root = key + degree
        notes = [root - 12] + [root + s for s in CHORD[kind]]
        voices = [(2 * math.pi * freq(m) / RATE, 0.55 if i == 0 else 0.32) for i, m in enumerate(notes)]
        attack, release = int(0.08 * n), int(0.35 * n)
        for t in range(n):
            env = min(1.0, t / attack, (n - t) / release)
            s = 0.0
            for w, a in voices:
                s += a * (math.sin(w * t) + 0.25 * math.sin(2 * w * t))
            out.append(s * env)
    peak = max(abs(x) for x in out) or 1.0
    return [x / peak * 0.5 for x in out]


def write_wav(path, loop, seconds):
    total = int(seconds * RATE)
    delay = int(0.013 * RATE)  # right channel slightly late: a little width
    fade = int(4 * RATE)
    pcm = array.array("h", bytes(4 * total))
    m = len(loop)
    for i in range(total):
        g = 1.0 if i < total - fade else (total - i) / fade
        pcm[2 * i] = int(loop[i % m] * g * 32767)
        pcm[2 * i + 1] = int(loop[(i - delay) % m] * g * 32767)
    with wave.open(path, "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(pcm.tobytes())


def frame(fid, body):
    return fid.encode() + struct.pack(">I", len(body)) + b"\0\0" + body


def text(fid, value):
    return frame(fid, b"\x00" + value.encode("latin-1"))


def id3(tags, cover_jpeg, lyrics):
    frames = b"".join(text(k, v) for k, v in tags.items())
    frames += frame("APIC", b"\x00image/jpeg\x00\x03\x00" + cover_jpeg)
    if lyrics:
        frames += frame("USLT", b"\x00eng\x00" + lyrics.encode("latin-1"))
    size = len(frames)
    syncsafe = bytes([(size >> 21) & 0x7F, (size >> 14) & 0x7F, (size >> 7) & 0x7F, size & 0x7F])
    return b"ID3\x03\x00\x00" + syncsafe + frames


def seconds(mmss):
    m, s = mmss.split(":")
    return int(m) * 60 + int(s)


def main(out):
    tmp = os.path.join(out, ".tmp")
    os.makedirs(tmp, exist_ok=True)
    for a in ALBUMS:
        svg = os.path.join(HERE, "covers", a["cover"] + ".svg")
        png, jpg = os.path.join(tmp, a["cover"] + ".png"), os.path.join(tmp, a["cover"] + ".jpg")
        subprocess.run([INKSCAPE, svg, "--export-type=png", "--export-width=800", "--export-filename=" + png],
                       check=True, capture_output=True)
        subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "88", png, "--out", jpg],
                       check=True, capture_output=True)
        cover = open(jpg, "rb").read()
        folder = os.path.join(out, "Music", a["artist"], a["album"])
        os.makedirs(folder, exist_ok=True)
        progressions = PROGRESSIONS[a["style"]]
        for i, (title, length, lyric) in enumerate(a["songs"]):
            loop = chord_loop(a["key"], progressions[i % len(progressions)], a["beat"] * (1 + 0.06 * (i % 3)))
            wav, raw = os.path.join(tmp, "song.wav"), os.path.join(tmp, "song.mp3")
            write_wav(wav, loop, seconds(length))
            subprocess.run(["lame", "--quiet", "-b", "192", "--cbr", wav, raw], check=True)
            words = open(os.path.join(HERE, "lyrics", lyric + ".lrc")).read() if lyric else None
            tags = {"TIT2": title, "TPE1": a["artist"], "TPE2": a["artist"], "TALB": a["album"],
                    "TRCK": f"{i + 1}/{len(a['songs'])}", "TYER": str(a["year"]), "TCON": a["genre"]}
            song = os.path.join(folder, f"{i + 1:02d} {title}.mp3")
            with open(song, "wb") as f:
                f.write(id3(tags, cover, words))
                f.write(open(raw, "rb").read())
            print(song, flush=True)
    for f in os.listdir(tmp):
        os.remove(os.path.join(tmp, f))
    os.rmdir(tmp)


if __name__ == "__main__":
    main(sys.argv[1])
