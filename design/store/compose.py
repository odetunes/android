"""Frames the raw screenshots for the Play Store: 1080 x 1920, the caption
above, the screen below with a soft glow in its own colour.

Usage: python3 compose.py RAW_DIR OUT_DIR
"""
import os, subprocess, sys

RAW, OUT = sys.argv[1], sys.argv[2]
INKSCAPE = "/Applications/Inkscape.app/Contents/MacOS/inkscape"
W, H = 1080, 1920

# (file, caption lines, glow colour, crop height of the raw screen or None for all of it)
SHOTS = [
    ("albums", ["No internet. No ads.", "No tracking."], "#7b5cff", None),
    ("sections", ["Loop any part,", "save it by name"], "#f2895c", None),
    ("lyrics", ["Synced lyrics that", "follow along"], "#d77fc0", None),
    ("light-album", ["Light or dark,", "your way"], "#2a9d8f", None),
    ("equalizer", ["A 10-band equalizer", "for every output"], "#8f86ff", None),
    ("settings", ["Crossfade, gapless,", "ReplayGain and more"], "#5a8cff", None),
    ("playlists", ["Playlists, favourites", "and your top songs"], "#e0607e", None),
    ("widgets", ["Widgets in every", "shape and size"], "#5a6cff", 1860),
]

TOP = 330      # where the screen starts, below the caption
BOTTOM = 80    # space left under it


def frame(name, lines, glow, crop):
    src = os.path.join(RAW, name + ".png")
    shown_h = crop or 2400
    box_h = H - TOP - BOTTOM
    scale = min(box_h / shown_h, 900 / 1080)
    w, h = 1080 * scale, shown_h * scale
    x, y = (W - w) / 2, TOP + (box_h - h) / 2
    r = 44 * scale
    text = "".join(
        f'<text x="{W / 2}" y="{150 + i * 84}" text-anchor="middle" font-family="Roboto" font-weight="500" '
        f'font-size="68" fill="#fff">{line}</text>' for i, line in enumerate(lines))
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="{W}" height="{H}" viewBox="0 0 {W} {H}">
  <defs>
    <radialGradient id="glow" cx="0.5" cy="0.62" r="0.6"><stop offset="0" stop-color="{glow}" stop-opacity="0.55"/><stop offset="1" stop-color="{glow}" stop-opacity="0"/></radialGradient>
    <clipPath id="screen"><rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}"/></clipPath>
  </defs>
  <rect width="{W}" height="{H}" fill="#161616"/>
  <rect width="{W}" height="{H}" fill="url(#glow)"/>
  {text}
  <g clip-path="url(#screen)">
    <svg x="{x}" y="{y}" width="{w}" height="{h}" viewBox="0 0 1080 {shown_h}" preserveAspectRatio="xMidYMin slice">
      <image width="1080" height="2400" xlink:href="{src}"/>
    </svg>
  </g>
  <rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="none" stroke="#ffffff" stroke-opacity="0.16" stroke-width="3"/>
</svg>'''
    path = os.path.join(OUT, name + ".svg")
    open(path, "w").write(svg)
    return path


os.makedirs(OUT, exist_ok=True)
for i, (name, lines, glow, crop) in enumerate(SHOTS, 1):
    svg = frame(name, lines, glow, crop)
    png = os.path.join(OUT, f"{i}_{name}.png")
    subprocess.run([INKSCAPE, svg, "--export-type=png", "--export-png-color-mode=RGB_8", "--export-filename=" + png],
                   check=True, capture_output=True)
    print(png)
