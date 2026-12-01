"""Alagard with Vietnamese: the DawnCraft-style pixel font, extended with every Vietnamese letter.

    python scripts/gen_alagard_vi.py            # writes scripts/resourcepack_fonts/alagard_vi.ttf + preview

Alagard (by Hewett Tsoi / Pix3M, as shipped in Frozy's "Alagard Font" resource pack used by DawnCraft)
has only 100 glyphs: no Vietnamese at all. It is drawn on a 16 px grid (64 units per pixel, cap 11,
x-height 8, descender 3), so new letters are built on that grid: the base letter is rasterised to
pixels, pixel-art marks are added (circumflex, breve, horn, stroke, and the five tone marks), and the
result is turned back into square TrueType contours. Also adds a few punctuation marks the mod's text
uses (· — … « » ’ “ ”). gen_resourcepack.py puts the font into the eldenring_style pack.
Needs fontTools and Pillow.
"""
import os
import sys
import unicodedata

from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONTS = os.path.join(ROOT, "scripts", "resourcepack_fonts")
SRC = os.path.join(FONTS, "alagard.ttf")
OUT = os.path.join(FONTS, "alagard_vi.ttf")
U = 64          # font units per pixel
EM = 16         # pixels per em

# Pixel-art marks, (x, y) with y up; drawn centred over the letter's ink.
MARKS = {
    "acute": [(0, 0), (1, 1)],
    "grave": [(0, 1), (1, 0)],
    "hook": [(0, 2), (1, 2), (2, 1), (1, 0)],
    "tilde": [(0, 0), (1, 1), (2, 0), (3, 1)],
    "circumflex": [(0, 0), (1, 1), (2, 0)],
    "breve": [(0, 1), (1, 0), (2, 0), (3, 1)],
}
TONES = {"́": "acute", "̀": "grave", "̉": "hook", "̃": "tilde", "̣": "dot"}
BASE_MARK = {"̂": "circumflex", "̆": "breve", "̛": "horn"}


def raster(font, ch):
    """The glyph as a set of (x, y) pixels, y up from the baseline, and its advance in pixels."""
    pil = ImageFont.truetype(SRC, EM)
    img = Image.new("1", (EM * 2, EM * 2), 0)
    ImageDraw.Draw(img).text((0, EM // 2), ch, font=pil, fill=1)
    ascent = pil.getmetrics()[0]
    pts = {(x, ascent + EM // 2 - 1 - y) for y in range(img.height) for x in range(img.width) if img.getpixel((x, y))}
    adv = font["hmtx"][font.getBestCmap()[ord(ch)]][0] // U
    return pts, adv


def add_mark(pts, mark, top, lowest=0):
    if not pts:
        return pts
    xs = [x for x, _ in pts]
    cx = (min(xs) + max(xs)) / 2
    if mark == "dot":
        return pts | {(round(cx), lowest - 2)}
    shape = MARKS[mark]
    w = max(x for x, _ in shape) + 1
    x0 = round(cx - (w - 1) / 2)
    return pts | {(x0 + x, top + y) for x, y in shape}


def add_horn(pts):
    top = max(y for _, y in pts)
    right = max(x for x, y in pts if y >= top - 1)
    return pts | {(right + 1, top), (right + 1, top + 1), (right, top + 1)}


def add_stroke(pts, upper):
    """đ / Đ: a short bar across the stem (d's ascender, D's left stem)."""
    if upper:
        y = 5
        stem = min(x for x, yy in pts if yy == y)
        return pts | {(stem - 1, y), (stem + 1, y)} | {(stem, y)}
    y = 9
    stem_xs = [x for x, yy in pts if yy == y]
    stem = max(stem_xs) if stem_xs else max(x for x, _ in pts)
    return pts | {(stem - 1, y), (stem + 1, y), (stem - 2, y)}


def to_glyph(pts, adv):
    pen = TTGlyphPen(None)
    rows = {}
    for x, y in pts:
        rows.setdefault(y, []).append(x)
    for y, xs in rows.items():
        xs.sort()
        start = prev = xs[0]
        for x in xs[1:] + [None]:
            if x is not None and x == prev + 1:
                prev = x
                continue
            x0, x1, y0, y1 = start * U, (prev + 1) * U, y * U, (y + 1) * U
            pen.moveTo((x0, y0)); pen.lineTo((x0, y1)); pen.lineTo((x1, y1)); pen.lineTo((x1, y0)); pen.closePath()
            if x is not None:
                start = prev = x
    g = pen.glyph()
    return g, max(adv, (max(x for x, _ in pts) + 2) if pts else adv) * U


def build():
    font = TTFont(SRC)
    cmap = font.getBestCmap()
    glyf, hmtx = font["glyf"], font["hmtx"]
    vowels = "aeiouyAEIOUY"
    targets = []
    for cp in list(range(0x00C0, 0x0250)) + list(range(0x1EA0, 0x1EFA)):
        ch = chr(cp)
        d = unicodedata.normalize("NFD", ch)
        if d[0] in vowels + "dD" and all(c in TONES or c in BASE_MARK for c in d[1:]):
            targets.append(ch)
    targets += ["đ", "Đ"]
    made = 0
    for ch in dict.fromkeys(targets):
        if ord(ch) in cmap:
            continue
        d = unicodedata.normalize("NFD", ch)
        base = "d" if ch == "đ" else "D" if ch == "Đ" else d[0]
        if ord(base) not in cmap:
            continue
        pts, adv = raster(font, base)
        upper = base.isupper()
        top = max(y for _, y in pts) + 2          # first mark row: one empty row above the letter
        lowest = min(y for _, y in pts)
        if ch in "đĐ":
            pts = add_stroke(pts, upper)
        for m in d[1:]:
            if m in BASE_MARK:
                if BASE_MARK[m] == "horn":
                    pts = add_horn(pts)
                else:
                    pts = add_mark(pts, BASE_MARK[m], top)
                    top += 2                      # tone goes above the circumflex / breve
        for m in d[1:]:
            if m in TONES:
                pts = add_mark(pts, TONES[m], top, lowest)
        g, w = to_glyph(pts, adv)
        name = f"uni{ord(ch):04X}"
        glyf[name] = g
        hmtx[name] = (w, 0)
        for table in font["cmap"].tables:
            if table.isUnicode():
                table.cmap[ord(ch)] = name
        made += 1
    # punctuation used in the mod's text
    extra = {"·": ({(1, 3), (1, 4), (2, 3), (2, 4)}, 4), "—": ({(x, 4) for x in range(0, 10)}, 11),
             "…": ({(0, 0), (2, 0), (4, 0)}, 6), "’": ({(1, 9), (1, 10), (0, 8)}, 3),
             "“": ({(1, 9), (1, 10), (0, 8), (3, 9), (3, 10), (2, 8)}, 5),
             "”": ({(1, 9), (1, 10), (0, 8), (3, 9), (3, 10), (2, 8)}, 5),
             "«": ({(2, 6), (1, 5), (0, 4), (1, 3), (2, 2), (5, 6), (4, 5), (3, 4), (4, 3), (5, 2)}, 7),
             "»": ({(0, 6), (1, 5), (2, 4), (1, 3), (0, 2), (3, 6), (4, 5), (5, 4), (4, 3), (3, 2)}, 7)}
    for ch, (pts, adv) in extra.items():
        if ord(ch) in cmap:
            continue
        g, w = to_glyph(pts, adv)
        name = f"uni{ord(ch):04X}"
        glyf[name] = g
        hmtx[name] = (w, 0)
        for table in font["cmap"].tables:
            if table.isUnicode():
                table.cmap[ord(ch)] = name
        made += 1
    font.setGlyphOrder(list(glyf.glyphOrder))   # glyf[name] = g already appended the new names
    for rec in font["name"].names:
        if rec.nameID in (1, 4, 6):
            rec.string = "Alagard VI"
    font.save(OUT)
    return made


def preview(path):
    lines = ["Đặt chân tới Mt. Gelmir", "Hạ Godrick the Grafted · Phần thưởng: 1 Great Rune",
             "Kiếm thánh hiến tế của Rykard — Sát thương: 21",
             "ăâđêôơư ĂÂĐÊÔƠƯ àảãáạ ằẳẵắặ ầẩẫấậ ềểễếệ ỉĩíị ồổỗốộ ờởỡớợ ừửữứự ỳỷỹýỵ"]
    f = ImageFont.truetype(OUT, EM)
    img = Image.new("RGB", (1400, 30 + 26 * len(lines)), (24, 20, 16))
    d = ImageDraw.Draw(img)
    for i, t in enumerate(lines):
        d.text((10, 10 + 26 * i), t, font=f, fill=(235, 220, 180))
    img = img.resize((img.width * 2, img.height * 2), Image.NEAREST)
    img.save(path)


if __name__ == "__main__":
    n = build()
    print(f"alagard_vi.ttf: +{n} glyphs -> {os.path.relpath(OUT, ROOT)}")
    if len(sys.argv) > 1:
        preview(sys.argv[1])
