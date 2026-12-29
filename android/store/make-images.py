#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Draws the store icon (512 x 512) and the feature picture (1024 x 500) from the app's own icon.

The shapes come from ic_launcher_foreground.xml, the colour from colors.xml and
the name from brand.properties, so the pictures follow a change of the icon.
Google Play wants the icon as a full square with 32 bits and rounds it itself,
and the feature picture without transparency.

Usage:  python3 android/store/make-images.py
Needs:  Pillow, on the computer of whoever changes the pictures only. The text
        is in Aileron (CC0), the font that Pillow brings along.
"""

import math
import re
import xml.etree.ElementTree as ElementTree
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ANDROID = Path(__file__).resolve().parent.parent
RES = ANDROID / "app" / "src" / "main" / "res"
METADATA = ANDROID / "fastlane" / "metadata" / "android"
NAME = "{http://schemas.android.com/apk/res/android}"
SMOOTH = 4  # drawn this many times larger, then made smaller
WHITE = "#FFFFFF"


def arc(start, radius, large, sweep, end):
    """Points on a circle's arc from start to end; the rules are those of SVG."""
    (x1, y1), (x2, y2) = start, end
    dx, dy = x2 - x1, y2 - y1
    distance = math.hypot(dx, dy)
    radius = max(radius, distance / 2)
    height = math.sqrt(radius**2 - (distance / 2) ** 2) * (1 if large != sweep else -1)
    cx = (x1 + x2) / 2 - height * dy / distance
    cy = (y1 + y2) / 2 + height * dx / distance
    first = math.atan2(y1 - cy, x1 - cx)
    turn = math.atan2(y2 - cy, x2 - cx) - first
    if sweep and turn <= 0:
        turn += math.tau
    if not sweep and turn >= 0:
        turn -= math.tau
    return [
        (cx + radius * math.cos(first + turn * i / 200), cy + radius * math.sin(first + turn * i / 200))
        for i in range(1, 201)
    ]


def outline(path):
    """The points of one closed shape. Knows only what the icon uses: M, L, A, a and Z."""
    points = []
    for command, rest in re.findall(r"([A-Za-z])([^A-Za-z]*)", path):
        n = [float(x) for x in re.findall(r"-?[\d.]+", rest)]
        if command in "ML":
            points.append((n[0], n[1]))
        elif command in "Aa":
            for i in range(0, len(n), 7):
                x, y = points[-1] if command == "a" else (0, 0)
                points += arc(points[-1], n[i], n[i + 3] == 1, n[i + 4] == 1, (x + n[i + 5], y + n[i + 6]))
        elif command != "Z":
            raise SystemExit(f"the icon uses {command}, which this script does not know")
    return points


def icon_shapes():
    """The icon's shapes in dp, of which the picture has 108 on each side."""
    group = ElementTree.parse(RES / "drawable" / "ic_launcher_foreground.xml").getroot().find("group")
    scale, left, top = (float(group.get(NAME + key)) for key in ("scaleX", "translateX", "translateY"))
    return [
        [(x * scale + left, y * scale + top) for x, y in outline(path.get(NAME + "pathData"))] for path in group
    ]


def draw_icon(draw, left, top, size, colour):
    """The inner 72 dp, which is what a home screen shows, on a square of this size."""
    for shape in icon_shapes():
        draw.polygon(
            [((left + (x - 18) * size / 72) * SMOOTH, (top + (y - 18) * size / 72) * SMOOTH) for x, y in shape],
            fill=colour,
        )


def main():
    colours = ElementTree.parse(RES / "values" / "colors.xml").getroot()
    dark = next(c.text for c in colours if c.get("name") == "ic_launcher_background")
    name = re.search(r"^name=(.+)$", (ANDROID / "brand.properties").read_text(encoding="utf-8"), re.M)[1]

    icon = Image.new("RGB", (512 * SMOOTH, 512 * SMOOTH), dark)
    draw_icon(ImageDraw.Draw(icon), 0, 0, 512, WHITE)
    icon = icon.resize((512, 512), Image.Resampling.LANCZOS).convert("RGBA")

    feature = Image.new("RGB", (1024 * SMOOTH, 500 * SMOOTH), dark)
    draw = ImageDraw.Draw(feature)
    font = ImageFont.load_default(72 * SMOOTH)
    # Icon and name as one group in the middle: Google Play may cut off the edges.
    size, gap = 220, -16
    width = size + gap + draw.textlength(name, font=font) / SMOOTH
    left = (1024 - width) / 2
    draw_icon(draw, left, (500 - size) / 2, size, WHITE)
    draw.text(((left + size + gap) * SMOOTH, 250 * SMOOTH), name, font=font, fill=WHITE, anchor="lm")
    feature = feature.resize((1024, 500), Image.Resampling.LANCZOS)

    for language in sorted(METADATA.iterdir()):
        folder = language / "images"
        folder.mkdir(exist_ok=True)
        icon.save(folder / "icon.png", optimize=True)
        feature.save(folder / "featureGraphic.png", optimize=True)
        print(f"written: {folder.relative_to(ANDROID)}")


if __name__ == "__main__":
    main()
