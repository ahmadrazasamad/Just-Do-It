"""
Generates the system splash icon of JUST DO IT from the measured animation in
docs/splash-reference/splash-timing.md:

  app/src/main/res/drawable/avd_splash_icon.xml     animated icon (Android 12+): ring, then tick
  app/src/main/res/drawable/splash_icon_static.xml  static icon (Android 8-11)
  app/src/main/res/values/splash_icon.xml           icon size and animation duration, shared with Kotlin

Run from the project folder:  python tools/splash/generate_splash_icon.py
Options (only if One UI cuts the system splash short, see the spec):
  --drop-lead     drop the 0.17 s blank lead (frames 0-5)
  --speed 1.25    play ring + tick faster by this factor

The output files are committed; re-run this script only to change the animation.
"""

import argparse
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app" / "src" / "main" / "res"

FPS = 30

# Splash icon geometry (Android 12+ "icon without background"): a 288dp canvas whose visible
# part is a circle 192dp across. The logo icon (159.19 SVG units) is drawn 160dp across, centered.
CANVAS_DP = 288
ICON_DP = 160
ICON_UNITS = 159.19
SCALE = ICON_DP / ICON_UNITS
OFFSET = (CANVAS_DP - ICON_DP) / 2

# Shapes, in SVG units (see splash-timing.md "Icon geometry").
RING_FILL = ("M79.6,159.19a79.1,79.1,0,0,1-45.94-14.58l13-18.37A57.1,57.1,0,1,0,79.6,22.5,"
             "57.45,57.45,0,0,0,23.88,67.06l-22-4.92A79.6,79.6,0,1,1,79.6,159.19Z")
MARK_FILL = ("M19.22,132.67l-6.17-9.39A79.25,79.25,0,0,1,0,79.6H22.5a57,57,0,0,0,4.11,21.31"
             "L73.42,70.19l12.14-8L98,80.94,85.8,89Z")
RING_CENTERLINE = "M40.18,135.44 A68.35,68.35 0 1 0 12.91,64.62"
RING_LEN = 349.0
TICK_ARC = "M11.25,79.6 A68.35,68.35 0 0 0 22.46,117.1"
ARC_LEN = 39.72
TICK_LINE = "M22.46,117.1 L91.78,71.57"
LINE_LEN = 82.94
TICK_LEN = 122.66
CORNER = "M22.46,117.1 L13.05,123.28 L19.22,132.67 L28.64,126.5 Z"

# Measured progress per frame (splash-timing.md). Ring in degrees, frames 0-25 (0-5 blank);
# tick in units along the centerline, frames 25-45.
RING_DEG = [0, 0, 0, 0, 0, 0, .1, .9, 2.3, 4.3, 7.2, 11.0, 15.9, 21.9, 29.5, 38.9, 50.9, 65.9,
            86.3, 111.7, 151.4, 204.3, 253.5, 280.1, 291.1, 293.6]
RING_DONE_DEG = 293.6
TICK_START = 25
TICK_UNITS = [0, 2.1, 4.3, 8.5, 13.8, 19.2, 26.4, 35.4, 49, 53.5, 62, 70.2, 78.6, 87, 94.3,
              102.7, 109, 114.3, 118.5, 120.6, 122.66]
LAST_FRAME = 45

TRAIL_COPIES = 4       # extra strokes ahead of the solid edge
TRAIL_ALPHA = 0.25
TRAIL_FACTOR = 0.45    # tail length = 0.45 x progress gained in the last frame


def table(values, start, f):
    """Linear interpolation in a per-frame table that starts at frame `start`."""
    x = f - start
    if x <= 0:
        return values[0]
    if x >= len(values) - 1:
        return values[-1]
    i = math.floor(x)
    return values[i] + (values[i + 1] - values[i]) * (x - i)


def ring_progress(f):
    return table([d / RING_DONE_DEG for d in RING_DEG], 0, f)


def tick_progress(f):
    return table([u / TICK_LEN for u in TICK_UNITS], TICK_START, f)


def trail_lengths(total, p, v):
    """Ends of the solid stroke (index 0) and the 4 trail copies, in units (splash-timing.md)."""
    c = p * total
    t = TRAIL_FACTOR * v * total
    s = max(0.0, c - t / 2)
    return [min(total, s + t * j / TRAIL_COPIES) for j in range(TRAIL_COPIES + 1)]


def state(f):
    """Every animated value of the icon at (possibly fractional) frame f."""
    out = {}
    rp = ring_progress(f)
    rv = rp - ring_progress(f - 1)
    for j, length in enumerate(trail_lengths(RING_LEN, rp, rv)):
        out[f"ring_{j}"] = length / RING_LEN
    tp = tick_progress(f)
    tv = tp - tick_progress(f - 1)
    ends = trail_lengths(TICK_LEN, tp, tv)
    past_corner = ends[0] > ARC_LEN  # the solid stroke has passed the junction
    for j, s in enumerate(ends):
        out[f"arc_{j}"] = min(s, ARC_LEN) / ARC_LEN
        out[f"line_{j}"] = (max(0.0, s - ARC_LEN) if past_corner else 0.0) / LINE_LEN
    out["corner"] = 1.0 if past_corner else 0.0
    return out


def corner_frame():
    """The fractional frame at which the solid tick stroke passes the junction."""
    lo, hi = TICK_START, LAST_FRAME
    for f in range(TICK_START, LAST_FRAME + 1):
        if state(f)["corner"] > 0:
            lo, hi = f - 1, f
            break
    for _ in range(40):  # bisection
        mid = (lo + hi) / 2
        if state(mid)["corner"] > 0:
            hi = mid
        else:
            lo = mid
    return hi


def build(drop_lead, speed):
    first = 6 if drop_lead else 0
    span = LAST_FRAME - first
    duration_ms = round(span / FPS / speed * 1000)

    fc = corner_frame()
    frames = sorted(set(range(first, LAST_FRAME + 1)) | {fc - 0.01, fc})
    samples = [(f, state(f)) for f in frames]
    names = list(samples[0][1].keys())

    def keyframes(name):
        pts = [((f - first) / span, st[name]) for f, st in samples]
        kept = []
        for i, (fr, val) in enumerate(pts):
            prev_same = i > 0 and abs(pts[i - 1][1] - val) < 1e-6
            next_same = i < len(pts) - 1 and abs(pts[i + 1][1] - val) < 1e-6
            if i in (0, len(pts) - 1) or not (prev_same and next_same):
                kept.append((max(0.0, min(1.0, fr)), val))
        return kept

    def num(x):
        return f"{x:.5f}".rstrip("0").rstrip(".") or "0"

    paths = []
    for j in range(TRAIL_COPIES + 1):
        alpha = "" if j == 0 else f'\n                android:strokeAlpha="{TRAIL_ALPHA}"'
        paths.append(f'''            <path
                android:name="ring_{j}"
                android:pathData="{RING_CENTERLINE}"
                android:strokeColor="@color/logo_ring"
                android:strokeWidth="22.5"{alpha}
                android:strokeLineCap="butt"
                android:trimPathEnd="0" />''')
    tick = []
    for part, data, width in (("arc", TICK_ARC, "22.6"), ("line", TICK_LINE, "23")):
        for j in range(TRAIL_COPIES + 1):
            alpha = "" if j == 0 else f'\n                    android:strokeAlpha="{TRAIL_ALPHA}"'
            tick.append(f'''                <path
                    android:name="{part}_{j}"
                    android:pathData="{data}"
                    android:strokeColor="@color/logo_mark"
                    android:strokeWidth="{width}"{alpha}
                    android:strokeLineCap="butt"
                    android:trimPathEnd="0" />''')
    tick.append(f'''                <path
                    android:name="corner"
                    android:pathData="{CORNER}"
                    android:fillColor="@color/logo_mark"
                    android:fillAlpha="0" />''')

    targets = []
    for name in names:
        prop = "fillAlpha" if name == "corner" else "trimPathEnd"
        kfs = "\n".join(
            f'                        <keyframe android:fraction="{num(fr)}" android:value="{num(v)}" />'
            for fr, v in keyframes(name)
        )
        targets.append(f'''    <target android:name="{name}">
        <aapt:attr name="android:animation">
            <objectAnimator
                android:duration="{duration_ms}"
                android:interpolator="@android:anim/linear_interpolator">
                <propertyValuesHolder
                    android:propertyName="{prop}"
                    android:valueType="floatType">
{kfs}
                </propertyValuesHolder>
            </objectAnimator>
        </aapt:attr>
    </target>''')

    header = f'''<?xml version="1.0" encoding="utf-8"?>
<!--
    GENERATED by tools/splash/generate_splash_icon.py from docs/splash-reference/splash-timing.md.
    Don't edit by hand: change the script and run it again.
'''
    avd = header + f'''
    System splash icon for Android 12+: the ring draws, then the tick, each with a soft
    (motion-blurred) leading edge made of 4 extra strokes at {int(TRAIL_ALPHA * 100)}% opacity ahead of the solid one.
    Frames {first}-{LAST_FRAME} of the 30 fps reference, {duration_ms} ms{"" if speed == 1 else f" (sped up {speed}x)"}.
    Colors come from @color/logo_ring and @color/logo_mark (white tick in the dark theme).
-->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        <vector
            android:width="{CANVAS_DP}dp"
            android:height="{CANVAS_DP}dp"
            android:viewportWidth="{CANVAS_DP}"
            android:viewportHeight="{CANVAS_DP}">
            <group
                android:scaleX="{num(SCALE)}"
                android:scaleY="{num(SCALE)}"
                android:translateX="{num(OFFSET)}"
                android:translateY="{num(OFFSET)}">
{chr(10).join(paths)}
                <group android:name="tick">
                    <!-- The tick is revealed inside the real tick shape, so its edges are exact. -->
                    <clip-path android:pathData="{MARK_FILL}" />
{chr(10).join(tick)}
                </group>
            </group>
        </vector>
    </aapt:attr>
{chr(10).join(targets)}
</animated-vector>
'''
    static = header + f'''
    System splash icon for Android 8-11 (no animation there): the finished logo icon,
    same size and position as the animated one.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{CANVAS_DP}dp"
    android:height="{CANVAS_DP}dp"
    android:viewportWidth="{CANVAS_DP}"
    android:viewportHeight="{CANVAS_DP}">
    <group
        android:scaleX="{num(SCALE)}"
        android:scaleY="{num(SCALE)}"
        android:translateX="{num(OFFSET)}"
        android:translateY="{num(OFFSET)}">
        <path
            android:fillColor="@color/logo_ring"
            android:pathData="{RING_FILL}" />
        <path
            android:fillColor="@color/logo_mark"
            android:pathData="{MARK_FILL}" />
    </group>
</vector>
'''
    values = header + f'''-->
<resources>
    <!-- Size of the logo icon on the system splash. The app splash draws it at the same size. -->
    <dimen name="splash_logo_icon_size">{ICON_DP}dp</dimen>
    <!-- Length of the animated system splash icon; the system splash stays up until it has played. -->
    <integer name="splash_icon_duration_ms">{duration_ms}</integer>
</resources>
'''
    return avd, static, values


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--drop-lead", action="store_true", help="drop the 0.17 s blank lead")
    parser.add_argument("--speed", type=float, default=1.0, help="play ring + tick faster by this factor")
    args = parser.parse_args()

    avd, static, values = build(args.drop_lead, args.speed)
    for path, text in ((RES / "drawable" / "avd_splash_icon.xml", avd),
                       (RES / "drawable" / "splash_icon_static.xml", static),
                       (RES / "values" / "splash_icon.xml", values)):
        path.write_text(text, encoding="utf-8", newline="\n")
        print("wrote", path.relative_to(ROOT))


if __name__ == "__main__":
    main()
