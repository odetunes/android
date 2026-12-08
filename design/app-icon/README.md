# App icon designs

The launcher icon's source designs, as SVG (open in a browser to view).

| File | Status |
|---|---|
| `current.svg` | **In use.** Built into the app as `res/drawable/ic_launcher_background.xml` + `ic_launcher_foreground.xml`, and the PNGs in `res/mipmap-*` (Android 7). |
| `alt-glow-flat-logo.svg` | Alternative, kept for later: dark icon, soft light from the top, logo white with a dark headband top. |
| `alt-glow-mirrored-logo.svg` | Alternative, kept for later: as above, but the logo fades opposite to the light, so nothing has a sharp edge. |

All three use the same logo at the same size, inside the adaptive icon's
66dp safe zone. On a dark wallpaper the two dark alternatives lose their
outline at the bottom; their light at the top keeps the top edge visible.

To switch to an alternative: redo the background and foreground layers from
it (Android vector drawables support the same radial gradients and
clip-paths) and redraw the Android 7 PNGs.
