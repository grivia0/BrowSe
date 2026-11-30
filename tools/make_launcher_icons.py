#!/usr/bin/env python3
"""Build the launcher icons from the reference artwork.

The reference is a 1280x1280 mockup: a blue rounded-square plate carrying a light shield
glyph, photographed on marble with a drop shadow. Launcher icons must be square with
their own transparency and, from API 26 on, an adaptive icon whose background and
foreground are separate layers. So this script

  1. finds the plate (the only strongly blue region, which skips the marble and the
     neutral shadow), and measures its bounding box, corner radius, colour and glyph,
  2. redraws plate and glyph at every density instead of downscaling a crop, which keeps
     the silhouette crisp at 48 px and drops the marble's JPEG noise,
  3. writes ic_launcher.png (rounded square), ic_launcher_round.png (circle) and
     ic_launcher_foreground.png (glyph only, for res/mipmap-anydpi-v26). The foreground
     doubles as the themed-icon monochrome layer, which only uses the glyph's alpha.

Run:  python3 tools/make_launcher_icons.py [source-image]     (needs Pillow and numpy)
The reference mockup is bundled next to this script; pass another image to rebuild the
icons from different artwork. Keep res/values/colors.xml#ic_launcher_background in sync
with the colour the script prints.
"""

import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

HERE = Path(__file__).resolve().parent
DEFAULT_SOURCE = HERE / "icon-source.jpg"
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SOURCE
RES = HERE.parent / "app/src/main/res"

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

# Adaptive icon layers are 108x108dp (the launcher masks them down to 66dp), so the glyph
# is scaled to 44% of the tile and sits well inside the safe zone.
ADAPTIVE_DP = 108
GLYPH_SCALE = 0.44
SUPERSAMPLE = 4
PREVIEW_SIZE = 1024

# The plate is dark and strongly blue while the mockup's backdrop is neutral, so a plain
# "blue minus red" test isolates it without picking up the marble or the drop shadow.
BLUE_OVER_RED = 50
BLUE_FLOOR = 100
RED_CEILING = 130
# Fraction of a row/column the plate must cover to count towards its bounding box, so a
# few stray pixels cannot widen it.
COVERAGE = 0.05
# The glyph is much lighter than the plate; its interior detail (the "Y") is
# plate-coloured, so it stays a hole in the mask and shows the plate behind it.
GLYPH_RED = 160
GLYPH_GREEN = 175
GLYPH_BLUE = 195
# The marble shows through the plate's rounded corners and is as light as the glyph, so
# only look this far inside the plate for it.
GLYPH_INSET = 0.17


def plate_mask(pixels):
    """Mask of the plate plus its glyph, ignoring the marble and the drop shadow."""
    red, green, blue = pixels[..., 0], pixels[..., 1], pixels[..., 2]
    return (blue - red > BLUE_OVER_RED) & (blue > BLUE_FLOOR) & (red < RED_CEILING)


def plate_box(mask):
    """Bounding box of the plate, in inclusive pixel coordinates."""
    height, width = mask.shape
    columns = np.flatnonzero(mask.sum(axis=0) > height * COVERAGE)
    rows = np.flatnonzero(mask.sum(axis=1) > width * COVERAGE)
    if not columns.size or not rows.size:
        raise SystemExit("could not find the plate in the source image")
    return int(columns[0]), int(rows[0]), int(columns[-1]), int(rows[-1])


def _longest_run(row):
    """The longest unbroken run of mask pixels in one row."""
    indices = np.flatnonzero(row)
    if not indices.size:
        return indices
    return max(np.split(indices, np.flatnonzero(np.diff(indices) > 1) + 1), key=len)


def corner_ratio(mask, box):
    """Corner radius as a fraction of the plate's side.

    A rounded rectangle of side `s` and radius `r` is `s - 2r` wide in its first row, so
    that row's chord gives the radius directly.
    """
    left, top, right, _ = box
    side = right - left + 1
    return (side - _longest_run(mask[top, left:right + 1]).size) / 2 / side


def median_colour(pixels, mask):
    """Median colour of the pixels the mask selects."""
    return tuple(int(value) for value in np.median(pixels[mask], axis=0))


# --- glyph ---


def glyph(pixels, box):
    """Alpha mask of the glyph, its colour, and its size and centre relative to the plate."""
    left, top, right, bottom = box
    side = right - left + 1
    plate = pixels[top:bottom + 1, left:right + 1]
    red, green, blue = plate[..., 0], plate[..., 1], plate[..., 2]

    inset = int(side * GLYPH_INSET)
    inside = np.zeros(plate.shape[:2], dtype=bool)
    inside[inset:side - inset, inset:side - inset] = True
    light = (
        (red > GLYPH_RED)
        & (green > GLYPH_GREEN)
        & (blue > GLYPH_BLUE)
        & (blue - red > 10)
        & inside
    )

    mask = Image.fromarray((light * 255).astype(np.uint8), "L")
    # Open then close: drop JPEG speckle, then mend single-pixel holes.
    mask = mask.filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))
    mask = mask.filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.MinFilter(3))
    glyph_box = mask.getbbox()
    if glyph_box is None:
        raise SystemExit("could not find the glyph inside the plate")

    colour = median_colour(plate, light)
    crop = mask.crop(glyph_box)
    # Where the glyph sits on the plate, as a fraction of the plate's side.
    centre = (
        (glyph_box[0] + glyph_box[2]) / 2 / side,
        (glyph_box[1] + glyph_box[3]) / 2 / side,
    )
    return crop, colour, crop.width / side, crop.height / side, centre


# --- artwork ---


def paste_glyph(canvas, glyph_crop, colour, width, height, centre):
    """Draw `glyph_crop` tinted `colour` at `width` x `height`, centred on `centre`."""
    tint = Image.new("RGBA", (width, height), colour + (255,))
    tint.putalpha(glyph_crop.resize((width, height), Image.LANCZOS))
    canvas.alpha_composite(
        tint,
        (round(centre[0] - width / 2), round(centre[1] - height / 2)),
    )


def plate_art(size, shape, radius, plate, glyph_crop, colour, width, height, centre,
              supersample=SUPERSAMPLE):
    """The plate in `shape` with the glyph on top, supersampled then downscaled."""
    big = size * supersample
    alpha = Image.new("L", (big, big), 0)
    outline = ImageDraw.Draw(alpha)
    box = (0, 0, big - 1, big - 1)
    if shape == "circle":
        outline.ellipse(box, fill=255)
    else:
        outline.rounded_rectangle(box, radius=round(radius * big), fill=255)

    art = Image.new("RGBA", (big, big), plate + (255,))
    paste_glyph(art, glyph_crop, colour, max(1, round(width * big)),
                max(1, round(height * big)), (centre[0] * big, centre[1] * big))
    art.putalpha(alpha)
    return art.resize((size, size), Image.LANCZOS)


def glyph_art(px, glyph_crop, colour, width, height):
    """Adaptive foreground: the glyph alone, centred on a transparent layer.

    The glyph mask already comes from the full-resolution mockup, so it is downscaled
    straight to the layer size instead of through an intermediate supersample.
    """
    art = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    paste_glyph(art, glyph_crop, colour, max(1, round(width * px)),
                max(1, round(height * px)), (px / 2, px / 2))
    return art


# --- main ---


def plate_colour(pixels, box):
    """Median colour of the plate's blue, ignoring the glyph."""
    left, top, right, bottom = box
    crop = pixels[top:bottom + 1, left:right + 1]
    return median_colour(crop, plate_mask(crop))


def hex_colour(colour):
    return "#{:02X}{:02X}{:02X}".format(*colour)


def main():
    image = Image.open(SOURCE).convert("RGB")
    pixels = np.asarray(image).astype(np.int16)
    mask = plate_mask(pixels)
    box = plate_box(mask)
    radius = corner_ratio(mask, box)
    plate = plate_colour(pixels, box)
    glyph_crop, colour, width, height, centre = glyph(pixels, box)

    print(f"source: {SOURCE} {image.width}x{image.height}")
    print(f"plate:  {box} {box[2] - box[0] + 1}px, radius {radius:.3f}, "
          f"colour {hex_colour(plate)}")
    print(f"glyph:  {glyph_crop.width}x{glyph_crop.height}, {width:.1%} x {height:.1%} "
          f"at ({centre[0]:.3f}, {centre[1]:.3f}), colour {hex_colour(colour)}")

    preview = RES.parents[2] / "build/icon-preview"
    preview.mkdir(parents=True, exist_ok=True)
    for shape, name in (("square", "ic_launcher"), ("circle", "ic_launcher_round")):
        art = plate_art(PREVIEW_SIZE, shape, radius, plate, glyph_crop, colour, width,
                        height, centre, supersample=1)
        art.save(preview / f"{name}_{PREVIEW_SIZE}.png")
    glyph_art(PREVIEW_SIZE, glyph_crop, colour, GLYPH_SCALE,
              GLYPH_SCALE * height / width).save(
        preview / f"ic_launcher_foreground_{PREVIEW_SIZE}.png")

    for density, size in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        plate_art(size, "square", radius, plate, glyph_crop, colour, width, height,
                  centre).save(folder / "ic_launcher.png")
        plate_art(size, "circle", radius, plate, glyph_crop, colour, width, height,
                  centre).save(folder / "ic_launcher_round.png")
        foreground = glyph_art(round(size * ADAPTIVE_DP / 48), glyph_crop, colour,
                               GLYPH_SCALE, GLYPH_SCALE * height / width)
        foreground.save(folder / "ic_launcher_foreground.png")
        print(f"{folder.name}: {size}x{size}, foreground "
              f"{foreground.width}x{foreground.height}")

    print(f"preview: {preview}")
    print(f"res/values/colors.xml -> ic_launcher_background = {hex_colour(plate)}")


if __name__ == "__main__":
    main()

