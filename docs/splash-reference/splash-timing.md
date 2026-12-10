# Splash animation: measured timing and geometry

Measured frame by frame from `Logo Animation.mp4` (1024×1024, 30 fps, 90 frames, 3.0 s).
`splash-compare.html` in this folder plays the real video frames (`original_frames.jpg`) side by side with a rebuild drawn from the SVG paths using exactly these numbers. To open it, serve the folder over HTTP (for example `python -m http.server` in this folder, then open `http://127.0.0.1:8000/splash-compare.html`). Mode 1 is the faithful copy of the video; mode 2 is the final splash. ◀/▶ steps one frame.

All coordinates are in the units of the logo SVG (`logo_Full Logo - Light BG.svg`, viewBox `0 0 324.43 159.19`). In the video, 1 unit = 2.645 px and the logo origin is at video pixel (73, 299). Use the official SVG colors (#00E5FF ring, #0A70FF check and text on light; white check and text on dark), not the video's (the video's cyan drifted to about #12F9F9 on export).

"Frame" always means a 30 fps frame: frame N is at N/30 s. Interpolate linearly between the listed frames.

## Icon geometry

- Ring and tick are the same annulus: center (79.6, 79.6), outer radius 79.6, inner radius 57.1, so the stroke centerline is radius 68.35 and the stroke width is 22.5. Butt caps everywhere.
- **Ring centerline** (for a trim path): `M40.18,135.44 A68.35,68.35 0 1 0 12.91,64.62`. It starts at the ring's bottom end (next to the tick) and runs counterclockwise on screen, through bottom → right → top, to the upper-left end. Length 349.0 units (292.57°).
- **Tick centerline**, two parts:
  - Short arm (arc): `M11.25,79.6 A68.35,68.35 0 0 0 22.46,117.1`, length 39.72.
  - Long arm (line): `M22.46,117.1 L91.78,71.57`, length 82.94.
  - Total 122.66. The parts meet at the junction (22.46, 117.1) with a 90° miter.
  - The miter corner is the square `22.46,117.1  13.05,123.28  19.22,132.67  28.64,126.5`. Show it (fully opaque) only once the solid stroke has passed the junction. Never draw a faint corner ahead of the stroke.
  - Clip the reveal to the real tick path (`#Icon` second path in the SVG) so the edges are exact.

## Ring progress (trim end), frames 0–25

Progress = degrees of the 292.57° ring drawn (the a = 0.5 point of the soft leading edge). Frames 0–5: nothing.

| Frame | 6 | 7 | 8 | 9 | 10 | 11 | 12 | 13 | 14 | 15 | 16 | 17 | 18 | 19 | 20 | 21 | 22 | 23 | 24 | 25 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Degrees | 0.1 | 0.9 | 2.3 | 4.3 | 7.2 | 11.0 | 15.9 | 21.9 | 29.5 | 38.9 | 50.9 | 65.9 | 86.3 | 111.7 | 151.4 | 204.3 | 253.5 | 280.1 | 291.1 | 293.6 (done) |

Slow start, fastest around frames 20–22, quick settle.

## Tick progress (trim end), frames 25–45

Progress = units along the 122.66-unit tick centerline (0–39.72 is the short arm, after that the long arm).

| Frame | 25 | 26 | 27 | 28 | 29 | 30 | 31 | 32 | 33 | 34 | 35 | 36 | 37 | 38 | 39 | 40 | 41 | 42 | 43 | 44 | 45 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Units | 0 | 2.1 | 4.3 | 8.5 | 13.8 | 19.2 | 26.4 | 35.4 | 49 | 53.5 | 62 | 70.2 | 78.6 | 87 | 94.3 | 102.7 | 109 | 114.3 | 118.5 | 120.6 | 122.66 (done) |

The value at frame 33 is deliberately past the junction (39.72), so the short arm and the corner are complete together at frame 33, as in the video. Between frames 32 and 33 the corner appears at once.

## Soft leading edge (ring and tick)

The video has motion blur on the leading edge. To recreate it:
- Tail length T = 0.45 × (progress gained in the last frame).
- The solid stroke ends at progress − T/2.
- Draw 4 extra copies of the stroke at 25% opacity, ending at progress − T/2 + T × j/4 (j = 1…4). Stacked, they fade out ahead of the solid edge.
- In an AnimatedVectorDrawable this works as 5 paths with their own `trimPathEnd` keyframes and alpha.

## Letter animation

Every letter does the same motion, starting one frame after the previous one, in reading order. The space and the line break each count as one step:

| Letter | J | U | S | T | (gap) | D | O | (gap) | I | T |
|---|---|---|---|---|---|---|---|---|---|---|
| Step index | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |

Start frame = base + step index. In the video the base is frame 52. In the final splash it's frame 62, just as the slide finishes.

Per-letter curve, by frames since that letter's start (x = 0 … 8, then at rest):

| x | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|---|
| Offset below final position (units) | 46 | 24 | 19.2 | 12.6 | 7.9 | 4.2 | 1.9 | 0.4 | 0 |
| Opacity | 0.12 | 0.60 | 0.78 | 0.82 | 0.89 | 0.95 | 0.97 | 0.99 | 1 |
| Blur, vertical (units, Gaussian σ) | 4 | 3 | 2 | 1.2 | 0.6 | 0.3 | 0 | 0 | 0 |

- Horizontal blur is half the vertical value.
- The letters are separate shapes in the SVG: `#Just` holds J, U, S, T; `#Do` holds D, O; `#It` holds I, T.
- There's no mask: the letters really travel up from below.

## Final splash timeline (frames at 30 fps)

| Frames | Time | Where | What |
|---|---|---|---|
| 0–5 | 0–0.17 s | System splash | Blank background |
| 6–25 | 0.2–0.83 s | System splash | Ring draws (table above), icon centered |
| 26–45 | 0.87–1.5 s | System splash | Tick draws (table above), icon centered |
| 46–47 | | App splash | Hold (identical frame to the end of the system splash) |
| 48–66 | 1.6–2.2 s | App splash | Icon slides left by 82.6 units, ease-in-out cubic |
| 62–79 | 2.07–2.63 s | App splash | Letters rise (base frame 62) |
| 80–~100 | | App splash | Hold, then fade into the main screen (about 0.35 s) |

- Centered icon = the full-logo icon shifted right by 82.6 units, so it sits at the logo's horizontal center (x = 162.2).
- The system splash must stay on screen until frame 45 has played (`setKeepOnScreenCondition`).
- If One UI cuts the system splash short: first drop frames 0–5, then if needed compress frames 6–45 by about 25%.
- In the video itself (mode 1 of the comparison page), there's no slide: the icon stays left, the ring is frames 6–25, the tick 26–45, the letters 52–69, then a hold until frame 89.
