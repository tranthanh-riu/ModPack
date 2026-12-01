"""Fog Gate texture: Minecraft's animated nether portal swirl recoloured to Elden Ring's pale gold fog.

    python scripts/gen_fog_gate_texture.py

Writes src/main/resources/assets/eldenring_core/textures/block/fog_gate.png (+ .mcmeta). Needs Pillow and
the ForgeGradle client jar (run any gradle task once).
"""
import io
import json
import os
import zipfile

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "eldenring_core", "textures", "block", "fog_gate.png")

DARK = (214, 170, 84)     # warm gold of the swirl troughs
LIGHT = (255, 252, 232)   # white-gold glow of the crests


def main():
    z = zipfile.ZipFile(JAR)
    src = Image.open(io.BytesIO(z.read("assets/minecraft/textures/block/nether_portal.png"))).convert("RGBA")
    mcmeta = json.loads(z.read("assets/minecraft/textures/block/nether_portal.png.mcmeta"))
    out = Image.new("RGBA", src.size)
    sp, op = src.load(), out.load()
    lum = [[0.3 * sp[x, y][0] + 0.2 * sp[x, y][1] + 0.5 * sp[x, y][2] for x in range(src.width)] for y in range(src.height)]
    lo = min(min(r) for r in lum)
    hi = max(max(r) for r in lum)
    for y in range(src.height):
        for x in range(src.width):
            t = (lum[y][x] - lo) / max(1.0, hi - lo)          # 0..1 over the whole swirl, full contrast
            t = t ** 1.2                                        # bright crests on a lighter gold
            col = tuple(int(DARK[i] + (LIGHT[i] - DARK[i]) * t) for i in range(3))
            op[x, y] = col + (int(165 + 75 * t),)              # misty: more see-through in troughs
    out.save(OUT)
    with open(OUT + ".mcmeta", "w", encoding="utf-8", newline="\n") as f:
        json.dump(mcmeta, f, indent=2)
    print(f"fog_gate.png {src.size} from nether_portal, frametime {mcmeta.get('animation', {}).get('frametime')}")


if __name__ == "__main__":
    main()
