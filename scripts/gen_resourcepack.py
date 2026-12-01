"""Build the "eldenring_style" resource pack (Elden Ring look) into the modpack overrides.

    python scripts/gen_resourcepack.py

Output: modpack/overrides/config/openloader/resources/eldenring_style/ (Open Loader turns it on for
every player). Everything is generated, do not edit the output by hand:
  - font      : Alagard (DawnCraft's pixel font) + Vietnamese letters (scripts/gen_alagard_vi.py)
  - GUI       : dark charcoal + aged-gold buttons/hotbar (drawn), parchment containers (vanilla
                textures recoloured so the hard-coded dark title text stays readable), dark menu tile
  - title     : "THE LANDS BETWEEN" logo, panorama from the team concept art (docs/images/regions)
  - lava      : (off) build_lava() can make a flowing lava texture, kept vanilla for now

Needs Pillow and the ForgeGradle Minecraft client jar (run any gradle task once).
"""
import io
import json
import math
import os
import random
import shutil
import zipfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "modpack", "overrides", "config", "openloader", "resources", "eldenring_style")
CLIENT_JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")
FONT_DIR = os.path.join(ROOT, "scripts", "resourcepack_fonts")
BODY_FONT = os.path.join(FONT_DIR, "eb_garamond.ttf")
TITLE_FONT = os.path.join(FONT_DIR, "cinzel.ttf")
CONCEPT = os.path.join(ROOT, "docs", "images", "regions", "4_altus_leyndell.png")

GOLD = (201, 167, 92)
GOLD_LIGHT = (240, 214, 150)
GOLD_DARK = (110, 88, 48)
CHAR = (22, 19, 15)
CHAR_LIGHT = (40, 35, 28)

# vanilla container palette -> parchment / umber (dark text 0x404040 stays readable)
PARCHMENT = {
    (198, 198, 198): (201, 188, 156),
    (255, 255, 255): (239, 228, 198),
    (85, 85, 85): (112, 96, 68),
    (139, 139, 139): (139, 124, 95),
    (55, 55, 55): (62, 53, 39),
    (33, 33, 33): (33, 27, 19),
    (0, 0, 0): (26, 20, 12),
}


def out_path(*parts):
    p = os.path.join(OUT, *parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    return p


def write_json(data, *parts):
    with open(out_path(*parts), "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def vanilla(jar, name):
    return Image.open(io.BytesIO(jar.read("assets/minecraft/textures/" + name))).convert("RGBA")


def recolor(img, mapping):
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = px[x, y]
            if a and (r, g, b) in mapping:
                px[x, y] = mapping[(r, g, b)] + (a,)
    return img


# --------------------------------------------------------------------------- GUI
def bevel_box(d, box, s, fill_top, fill_bottom, rim, inner):
    """Dark panel with a gold rim; s = pixel scale of the texture."""
    x0, y0, x1, y1 = box
    h = y1 - y0
    for i in range(h):
        t = i / max(1, h - 1)
        c = tuple(int(fill_top[k] + (fill_bottom[k] - fill_top[k]) * t) for k in range(3))
        d.line([(x0, y0 + i), (x1 - 1, y0 + i)], fill=c + (255,))
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(8, 6, 4, 255), width=s)
    d.rectangle([x0 + s, y0 + s, x1 - 1 - s, y1 - 1 - s], outline=rim + (255,), width=s)
    if inner:
        d.line([(x0 + 2 * s, y0 + 2 * s), (x1 - 1 - 2 * s, y0 + 2 * s)], fill=inner + (255,), width=1)
        # small diamond ornaments at both ends, like the Elden Ring menu rule
        for cx in (x0 + 4 * s, x1 - 4 * s):
            cy = (y0 + y1) // 2
            r = s
            d.polygon([(cx, cy - r), (cx + r, cy), (cx, cy + r), (cx - r, cy)], fill=rim + (255,))


def build_widgets(jar):
    s = 2
    base = vanilla(jar, "gui/widgets.png").resize((256 * s, 256 * s), Image.NEAREST)
    d = ImageDraw.Draw(base)
    # buttons: disabled (y46), normal (y66), hover (y86), 200x20 each
    d.rectangle([0, 46 * s, 200 * s - 1, 106 * s - 1], fill=(0, 0, 0, 0))
    bevel_box(d, (0, 46 * s, 200 * s, 66 * s), s, (30, 28, 25), (18, 16, 14), (70, 64, 54), None)
    bevel_box(d, (0, 66 * s, 200 * s, 86 * s), s, CHAR_LIGHT, CHAR, GOLD_DARK, (90, 74, 44))
    bevel_box(d, (0, 86 * s, 200 * s, 106 * s), s, (58, 48, 32), (30, 24, 16), GOLD_LIGHT, GOLD)
    # hotbar 182x22 at (0,0): dark slots with gold separators
    d.rectangle([0, 0, 182 * s - 1, 22 * s - 1], fill=(0, 0, 0, 0))
    d.rectangle([0, 0, 182 * s - 1, 22 * s - 1], fill=(14, 12, 9, 200), outline=GOLD_DARK + (255,), width=s)
    for i in range(9):
        x = (1 + i * 20) * s
        d.rectangle([x + s, 1 * s + s, x + 20 * s - s, 21 * s - s], outline=(60, 50, 34, 255), width=1)
    # selection 24x24 at (0,22)
    d.rectangle([0, 22 * s, 24 * s - 1, 46 * s - 1], fill=(0, 0, 0, 0))
    d.rectangle([0, 22 * s, 24 * s - 1, 46 * s - 1], outline=GOLD_LIGHT + (255,), width=s)
    d.rectangle([s, 23 * s, 23 * s - 1, 45 * s - 1], outline=GOLD + (200,), width=1)
    base.save(out_path("assets", "minecraft", "textures", "gui", "widgets.png"))


def build_containers(jar):
    count = 0
    for n in jar.namelist():
        if not n.endswith(".png"):
            continue
        rel = n[len("assets/minecraft/textures/"):]
        if not n.startswith("assets/minecraft/textures/gui/"):
            continue
        if not (rel.startswith("gui/container/") or rel in (
                "gui/recipe_book.png", "gui/demo_background.png", "gui/advancements/window.png",
                "gui/toasts.png", "gui/recipe_button.png")):
            continue
        img = recolor(vanilla(jar, rel), PARCHMENT)
        img.save(out_path("assets", "minecraft", "textures", *rel.split("/")))
        count += 1
    return count


def build_menu_background():
    rnd = random.Random(7)
    tile = Image.new("RGBA", (32, 32))
    px = tile.load()
    for y in range(32):
        for x in range(32):
            v = rnd.randint(-6, 6)
            crack = 10 if (x * 7 + y * 3) % 23 == 0 else 0
            px[x, y] = (max(0, 44 + v - crack), max(0, 38 + v - crack), max(0, 30 + v - crack), 255)
    for name in ("options_background.png", "light_dirt_background.png"):
        tile.save(out_path("assets", "minecraft", "textures", "gui", name))


# --------------------------------------------------------------------------- title
def gold_text(text, font_path, size, pad=12):
    font = ImageFont.truetype(font_path, size)
    l, t, r, b = font.getbbox(text)
    w, h = r - l + 2 * pad, b - t + 2 * pad
    mask = Image.new("L", (w, h))
    ImageDraw.Draw(mask).text((pad - l, pad - t), text, font=font, fill=255)
    grad = Image.new("RGBA", (w, h))
    gd = ImageDraw.Draw(grad)
    for y in range(h):
        k = y / max(1, h - 1)
        c = tuple(int(GOLD_LIGHT[i] * (1 - k) + GOLD_DARK[i] * k) for i in range(3))
        gd.line([(0, y), (w, y)], fill=c + (255,))
    shadow = mask.filter(ImageFilter.MaxFilter(5)).filter(ImageFilter.GaussianBlur(3))
    img = Image.new("RGBA", (w, h))
    img.paste((10, 6, 2, 230), (0, 0), shadow)
    img.paste(grad, (0, 0), mask)
    return img


def build_title():
    # Vanilla draws minecraft.png region (0,0)-(256,44) of a 256x64 texture; 4x resolution here.
    W, H = 1024, 256
    logo = Image.new("RGBA", (W, H))
    main = gold_text("THE LANDS BETWEEN", TITLE_FONT, 120)
    main.thumbnail((W - 16, 120))
    logo.alpha_composite(main, ((W - main.width) // 2, 4))
    sub = gold_text("· ELDEN RING CORE ·", BODY_FONT, 44, pad=6)
    sub.thumbnail((W // 2, 50))
    logo.alpha_composite(sub, ((W - sub.width) // 2, 176 - sub.height - 2))
    logo.save(out_path("assets", "minecraft", "textures", "gui", "title", "minecraft.png"))
    logo.save(out_path("assets", "minecraft", "textures", "gui", "title", "minceraft.png"))
    Image.new("RGBA", (128, 16)).save(out_path("assets", "minecraft", "textures", "gui", "title", "edition.png"))

    icon = Image.new("RGBA", (128, 128), CHAR + (255,))
    mark = gold_text("LB", TITLE_FONT, 90, pad=4)
    mark.thumbnail((110, 110))
    icon.alpha_composite(mark, ((128 - mark.width) // 2, (128 - mark.height) // 2))
    icon.save(out_path("pack.png"))

    # Panorama: the concept art and its mirror form a seamless 360 strip cut into the 4 side faces.
    art = Image.open(CONCEPT).convert("RGB")
    side = min(art.height, art.width // 2)
    top = (art.height - side) // 2
    strip = Image.new("RGB", (art.width * 2, side))
    band = art.crop((0, top, art.width, top + side))
    strip.paste(band, (0, 0))
    strip.paste(band.transpose(Image.FLIP_LEFT_RIGHT), (art.width, 0))
    face = strip.width // 4
    for i in range(4):
        img = strip.crop((i * face, 0, (i + 1) * face, side)).resize((1024, 1024), Image.LANCZOS)
        img.save(out_path("assets", "minecraft", "textures", "gui", "title", "background", f"panorama_{i}.png"))
    sky = art.crop((0, 0, art.width, max(1, art.height // 10))).resize((1, 1), Image.BOX).getpixel((0, 0))
    ground = art.crop((0, art.height * 9 // 10, art.width, art.height)).resize((1, 1), Image.BOX).getpixel((0, 0))
    Image.new("RGB", (1024, 1024), sky).save(out_path("assets", "minecraft", "textures", "gui", "title", "background", "panorama_4.png"))
    Image.new("RGB", (1024, 1024), tuple(int(c * 0.4) for c in ground)).save(
        out_path("assets", "minecraft", "textures", "gui", "title", "background", "panorama_5.png"))


# --------------------------------------------------------------------------- lava
def _periodic_noise(size, octaves, seed):
    rnd = random.Random(seed)
    waves = []
    for o in range(octaves):
        for _ in range(4):
            kx, ky = rnd.randint(1, 2 ** o + 1), rnd.randint(-(2 ** o) - 1, 2 ** o + 1)
            waves.append((kx, ky, rnd.random() * math.tau, 0.6 ** o, rnd.uniform(0.5, 1.5)))

    def f(x, y, t):
        v = 0.0
        for kx, ky, ph, amp, sp in waves:
            v += amp * math.sin(math.tau * (kx * x + ky * y) / size + ph + t * sp)
        return v
    return f


def lava_color(v):
    """v in 0..1: dark crust -> red -> orange -> yellow-white veins."""
    stops = [(0.0, (60, 8, 0)), (0.35, (150, 30, 0)), (0.6, (230, 90, 10)), (0.82, (255, 170, 40)), (1.0, (255, 245, 180))]
    for (a, ca), (b, cb) in zip(stops, stops[1:]):
        if v <= b:
            k = (v - a) / (b - a)
            return tuple(int(ca[i] + (cb[i] - ca[i]) * k) for i in range(3)) + (255,)
    return stops[-1][1] + (255,)


def lava_frames(size, frames, flow):
    noise = _periodic_noise(size, 3, 11 if flow else 5)
    vein = _periodic_noise(size, 2, 23)
    img = Image.new("RGBA", (size, size * frames))
    px = img.load()
    for fr in range(frames):
        t = math.tau * fr / frames
        shift = fr * size / frames if flow else 0.0   # flow texture scrolls one tile per cycle
        for y in range(size):
            for x in range(size):
                yy = (y - shift) % size
                n = noise(x, yy, t)
                w = abs(vein(x + 0.5 * n, yy, t * 0.5))
                v = 0.36 + 0.10 * n                    # mostly dark-red crust
                v += max(0.0, 0.40 - w) * 1.5          # thin glowing cracks between the plates
                px[x, fr * size + y] = lava_color(max(0.0, min(1.0, v)))
    return img


def build_lava():
    still = lava_frames(16, 20, flow=False)
    still.save(out_path("assets", "minecraft", "textures", "block", "lava_still.png"))
    write_json({"animation": {"frametime": 3, "interpolate": True}},
               "assets", "minecraft", "textures", "block", "lava_still.png.mcmeta")
    flow = lava_frames(32, 32, flow=True)
    flow.save(out_path("assets", "minecraft", "textures", "block", "lava_flow.png"))
    write_json({"animation": {"frametime": 2, "interpolate": True}},
               "assets", "minecraft", "textures", "block", "lava_flow.png.mcmeta")


# --------------------------------------------------------------------------- font + pack
def build_font():
    """Game font = Alagard, the pixel font DawnCraft uses (Frozy's "Alagard Font" pack: size 11, shift 0.8,
    oversample 10), in the Vietnamese-extended build from scripts/gen_alagard_vi.py so the optional
    Vietnamese language pack does not mix two fonts. Anything Alagard lacks falls back to vanilla."""
    shutil.copyfile(os.path.join(FONT_DIR, "alagard_vi.ttf"), out_path("assets", "eldenring_style", "font", "alagard_vi.ttf"))
    write_json({"providers": [
        {"type": "reference", "id": "minecraft:include/space"},
        {"type": "ttf", "file": "eldenring_style:alagard_vi.ttf", "shift": [0.0, 0.8], "size": 11.0, "oversample": 10.0},
        {"type": "reference", "id": "minecraft:include/default"},
        {"type": "reference", "id": "minecraft:include/unifont"},
    ]}, "assets", "minecraft", "font", "default.json")


def main():
    if os.path.isdir(OUT):  # empty it (the folder itself may be open in a shell/explorer)
        for entry in os.listdir(OUT):
            p = os.path.join(OUT, entry)
            if entry == "assets":   # keep the quest translations written by scripts/gen_quests.py
                for sub in os.listdir(p):
                    if sub != "eldenring_quests":
                        q = os.path.join(p, sub)
                        shutil.rmtree(q) if os.path.isdir(q) else os.remove(q)
                continue
            shutil.rmtree(p) if os.path.isdir(p) else os.remove(p)
    jar = zipfile.ZipFile(CLIENT_JAR)
    write_json({"pack": {"pack_format": 15,
                         "description": "§6Elden Ring Core§r — giao diện, font"}}, "pack.mcmeta")
    build_font()
    build_widgets(jar)
    n = build_containers(jar)
    build_menu_background()
    build_title()
    # build_lava()  # lava kept vanilla (team decision 2026-11-30); the generator stays for later
    with open(out_path("LICENSES.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("EB Garamond, Cinzel: SIL Open Font License 1.1.\n"
                "Container textures are recoloured Minecraft textures (Mojang); panorama from the team's concept art.\n")
    print(f"eldenring_style: widgets, {n} container textures, title -> {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    main()
