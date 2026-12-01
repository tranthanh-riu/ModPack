"""Remembrances: boss drops that are crafted into the boss weapons.

Writes, for every remembrance:
  - data/eldenring_core/recipes/<weapon>_from_<remembrance>.json  (shapeless: remembrance + a few vanilla items)
  - assets/eldenring_core/models/item/<remembrance>.json
  - assets/eldenring_core/textures/item/<remembrance>.png  (16x16 glowing relic, tinted per boss)
  - the item names and tooltip lines in lang/en_us.json and lang/vi_vn.json (other keys are kept)

Which boss drops which remembrance is in mechanic/RemembranceDrops.java, the items in registry/ModItems.java.
Run: python scripts/gen_remembrances.py
"""
import json
import math
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
NS = "eldenring_core"

# id: (English name, Vietnamese name, core colour, glow colour, [(weapon, [vanilla ingredients])])
REMEMBRANCES = {
    "remembrance_of_the_fell_omen": ("Remembrance of the Fell Omen", "Ký ức của Fell Omen", (120, 96, 70), (240, 200, 120),
                                     [("bloodhounds_fang", ["iron_ingot", "iron_ingot", "bone"])]),
    "remembrance_of_the_full_moon_queen": ("Remembrance of the Full Moon Queen", "Ký ức của Nữ hoàng Trăng tròn",
                                           (70, 110, 200), (190, 225, 255),
                                           [("moonveil", ["iron_ingot", "lapis_lazuli", "lapis_lazuli"])]),
    "remembrance_of_the_starscourge": ("Remembrance of the Starscourge", "Ký ức của Starscourge", (120, 50, 150), (230, 150, 255),
                                       [("starscourge_greatsword", ["iron_block", "obsidian", "amethyst_shard"])]),
    "remembrance_of_the_omen_king": ("Remembrance of the Omen King", "Ký ức của Vua Omen", (150, 120, 40), (255, 225, 110),
                                     [("bolt_of_gransax", ["gold_ingot", "gold_ingot", "lightning_rod"])]),
    "remembrance_of_hoarah_loux": ("Remembrance of Hoarah Loux", "Ký ức của Hoarah Loux", (170, 130, 40), (255, 235, 150),
                                   [("golden_halberd", ["gold_block", "stick", "stick"])]),
    "remembrance_of_the_blood_lord": ("Remembrance of the Blood Lord", "Ký ức của Chúa tể Máu", (130, 15, 25), (255, 80, 80),
                                      [("rivers_of_blood", ["iron_ingot", "redstone", "nether_wart"])]),
    "remembrance_of_the_blasphemous": ("Remembrance of the Blasphemous", "Ký ức của Kẻ Báng bổ", (140, 50, 20), (255, 150, 60),
                                       [("blasphemous_blade", ["gold_ingot", "blaze_rod", "magma_cream"])]),
    "remembrance_of_the_flame_of_ruin": ("Remembrance of the Flame of Ruin", "Ký ức của Ngọn lửa Hủy diệt",
                                         (150, 60, 10), (255, 190, 70),
                                         [("blasphemous_blade", ["gold_ingot", "blaze_rod", "magma_cream"])]),
    "remembrance_of_the_accursed": ("Remembrance of the Accursed", "Ký ức của Kẻ bị Nguyền", (40, 70, 110), (150, 210, 255),
                                    [("dark_moon_greatsword", ["diamond", "packed_ice", "lapis_block"])]),
    "remembrance_of_the_rot_goddess": ("Remembrance of the Rot Goddess", "Ký ức của Nữ thần Thối rữa", (170, 40, 40), (255, 160, 120),
                                       [("hand_of_malenia", ["iron_ingot", "gold_ingot", "red_mushroom"])]),
    "remembrance_of_the_black_blade": ("Remembrance of the Black Blade", "Ký ức của Lưỡi kiếm Đen", (30, 25, 30), (230, 60, 60),
                                       [("malikeths_black_blade", ["netherite_scrap", "obsidian", "coal_block"])]),
    "elden_remembrance": ("Elden Remembrance", "Elden Remembrance", (190, 150, 40), (255, 245, 190),
                          [("dark_moon_greatsword", ["diamond", "lapis_block", "amethyst_shard"]),
                           ("somber_smithing_stone", [])]),
}
LANG = {
    "en_us": {"tooltip.eldenring_core.remembrance": "Can be crafted into:",
              "tooltip.eldenring_core.remembrance.hint": "Combine at a crafting table. Used up when crafted."},
    "vi_vn": {"tooltip.eldenring_core.remembrance": "Có thể chế tạo thành:",
              "tooltip.eldenring_core.remembrance.hint": "Ghép ở bàn chế tạo. Mất đi sau khi chế tạo."},
}


def texture(core, glow):
    """A glowing relic: a bright orb with a darker core ring and a few rising wisps, like the game's remembrances."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    cx, cy = 7.5, 8.5
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - cx, (y - cy) * 1.05)
            if d <= 5.6:
                t = d / 5.6
                # white-hot centre fading to the glow colour, dark core colour at the rim
                if t < 0.35:
                    c = tuple(int(255 * (1 - t) + g * t) for g in glow)
                elif t < 0.8:
                    k = (t - 0.35) / 0.45
                    c = tuple(int(g * (1 - k) + cc * k) for g, cc in zip(glow, core))
                else:
                    c = tuple(int(cc * 0.6) for cc in core)
                px[x, y] = c + (255,)
            elif d <= 6.6:
                px[x, y] = glow + (90,)
    # wisps rising from the top
    for x, y, a in [(6, 2, 200), (7, 1, 160), (9, 2, 180), (8, 0, 110), (5, 3, 140), (10, 3, 150)]:
        px[x, y] = glow + (a,)
    px[6, 6] = (255, 255, 255, 255)
    px[7, 6] = (255, 255, 255, 230)
    return img


def main():
    recipes = os.path.join(RES, "data", NS, "recipes")
    models = os.path.join(RES, "assets", NS, "models", "item")
    textures = os.path.join(RES, "assets", NS, "textures", "item")
    for d in (recipes, models, textures):
        os.makedirs(d, exist_ok=True)
    lang = {k: dict(v) for k, v in LANG.items()}
    for rid, (en, vi, core, glow, outs) in REMEMBRANCES.items():
        lang["en_us"][f"item.{NS}.{rid}"] = en
        lang["vi_vn"][f"item.{NS}.{rid}"] = vi
        with open(os.path.join(models, rid + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{rid}"}}, f, indent=2)
            f.write("\n")
        texture(core, glow).save(os.path.join(textures, rid + ".png"))
        for weapon, extra in outs:
            ingredients = [{"item": f"{NS}:{rid}"}] + [{"item": f"minecraft:{i}"} for i in extra]
            count = 6 if weapon == "somber_smithing_stone" else 1
            recipe = {"type": "minecraft:crafting_shapeless", "category": "equipment" if count == 1 else "misc",
                      "ingredients": ingredients, "result": {"item": f"{NS}:{weapon}", "count": count}}
            with open(os.path.join(recipes, f"{weapon}_from_{rid}.json"), "w", encoding="utf-8", newline="\n") as f:
                json.dump(recipe, f, indent=2)
                f.write("\n")
    for code, keys in lang.items():
        path = os.path.join(RES, "assets", NS, "lang", code + ".json")
        with open(path, encoding="utf-8-sig") as f:
            data = json.load(f)
        data.update(keys)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
            f.write("\n")
    print(f"{len(REMEMBRANCES)} remembrances, {sum(len(v[4]) for v in REMEMBRANCES.values())} recipes")


if __name__ == "__main__":
    main()
