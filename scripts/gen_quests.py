"""Generate the FTB Quests book of the Lands Between from scripts/structure_plan.json.

    python scripts/gen_quests.py

Output (generated, do not edit by hand): modpack/overrides/config/ftbquests/quests/
One chapter per region, in the journey order Limgrave -> Liurnia -> Caelid -> Altus -> Gelmir ->
Giants -> Haligtree, then the endgame. Each chapter has:
  * main branch (top row): reach the region (biome tag eldenring_core:region/<r>) -> find the region
    landmark (structure task) -> defeat the region's main boss (kill task). The first quest of a
    chapter depends on the previous chapter's main boss, so the book unlocks region by region.
  * side branch (rows below, optional): one quest per other boss/dungeon of the region from the plan
    "unique" list: kill its boss when the entity is known (SIDE_BOSS), else find the structure.
Quest ids are stable hashes of their keys, so re-generating keeps players' progress.
"""
import hashlib
import json
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLAN = json.load(open(os.path.join(ROOT, "scripts", "structure_plan.json"), encoding="utf-8"))
OUT = os.path.join(ROOT, "modpack", "overrides", "config", "ftbquests", "quests")

ORDER = ["limgrave", "liurnia", "caelid", "altus", "gelmir", "giants", "haligtree"]
REGION = {  # title, short Vietnamese blurb, icon, main-boss weapon reward
    "limgrave": ("Limgrave", "Vùng khởi đầu. Đồng cỏ xanh, lâu đài Stormveil và Godrick the Grafted.",
                 "eldenring_core:site_of_grace", "eldenring_core:golden_halberd"),
    "liurnia": ("Liurnia of the Lakes", "Hồ nước dưới ánh trăng, học viện Raya Lucaria và Rennala.",
                "eldenring_core:moonveil", "eldenring_core:dark_moon_greatsword"),
    "caelid": ("Caelid", "Vùng đất đỏ thối rữa vì Scarlet Rot. Radahn chờ ở pháo đài rồng.",
               "eldenring_core:starscourge_greatsword", "eldenring_core:starscourge_greatsword"),
    "altus": ("Altus Plateau", "Cao nguyên hoàng kim và kinh đô Leyndell của Morgott.",
              "eldenring_core:sword_of_night_and_flame", "eldenring_core:sword_of_night_and_flame"),
    "gelmir": ("Mt. Gelmir", "Núi lửa, biển dung nham và lòng đất như địa ngục. Volcano Manor của Rykard.",
               "eldenring_core:blasphemous_blade", "eldenring_core:blasphemous_blade"),
    "giants": ("Mountaintops of the Giants", "Đỉnh núi băng giá, bão tuyết và lò rèn của Fire Giant.",
               "eldenring_core:bolt_of_gransax", "eldenring_core:bolt_of_gransax"),
    "haligtree": ("Miquella's Haligtree", "Cây thánh hồng giữa trời, vùng khó nhất. Malenia, Blade of Miquella.",
                  "eldenring_core:hand_of_malenia", "eldenring_core:hand_of_malenia"),
}
BOSS_NAME = {
    "eldenring_core:godrick": "Godrick the Grafted", "eldenring_core:rennala": "Rennala, Queen of the Full Moon",
    "eldenring_core:radahn": "Starscourge Radahn", "eldenring_core:morgott": "Morgott, the Omen King",
    "eldenring_core:rykard": "Rykard, Lord of Blasphemy", "eldenring_core:fire_giant": "Fire Giant",
    "eldenring_core:malenia": "Malenia, Blade of Miquella", "eldenring_core:radagon": "Radagon of the Golden Order",
}
LANDMARK_NAME = {
    "mega_castle": "Lâu đài Stormveil", "dark_goth_castle": "Học viện Raya Lucaria", "dragon_kings_fort": "Pháo đài Radahn",
    "prismatic_city": "Kinh đô Leyndell", "volcano_manor": "Volcano Manor", "giants_forge": "Lò rèn của Người khổng lồ",
    "haligtree_sacred": "Cây thánh Haligtree", "end_hub": "Điện thờ cuối cùng",
}
# Side bosses: structure id -> (boss entity, display name). Structures without an entry become "find" quests.
SIDE_BOSS = {
    "mowziesmobs:wrought_chamber": ("mowziesmobs:ferrous_wroughtnaut", "Ferrous Wroughtnaut"),
    "born_in_chaos_v1:dark_tower_forest": ("born_in_chaos_v1:supreme_bonescaller", "Supreme Bonescaller"),
    "born_in_chaos_v1:observation_tower_forest": ("born_in_chaos_v1:door_knight", "Door Knight"),
    "bosses_of_mass_destruction:lich_tower": ("bosses_of_mass_destruction:lich", "Night Lich"),
    "cataclysm:ruined_citadel": ("cataclysm:ender_guardian", "Ender Guardian"),
    "cataclysm:sunken_city": ("cataclysm:the_leviathan", "The Leviathan"),
    "cataclysm:cursed_pyramid": ("cataclysm:ancient_remnant", "Ancient Remnant"),
    "mowziesmobs:umvuthana_grove": ("mowziesmobs:umvuthi", "Umvuthi, the Sunbird"),
    "cataclysm:desert_site": ("cataclysm:wadjet", "Wadjet"),
    "cataclysm:ancient_factory": ("cataclysm:the_harbinger", "The Harbinger"),
    "cataclysm:burning_arena": ("cataclysm:ignis", "Ignis"),
    "cataclysm:soul_black_smith": ("cataclysm:netherite_monstrosity", "Netherite Monstrosity"),
    "bosses_of_mass_destruction:gauntlet_arena": ("bosses_of_mass_destruction:gauntlet", "Nether Gauntlet"),
    "bosses_of_mass_destruction:obsidilith_arena": ("bosses_of_mass_destruction:obsidilith", "Obsidilith"),
    "cataclysm:frosted_prison": ("cataclysm:maledictus", "Maledictus"),
    "mowziesmobs:frostmaw_spawn": ("mowziesmobs:frostmaw", "Frostmaw"),
    "mowziesmobs:monastery": ("mowziesmobs:sculptor", "Tongbi, the Sculptor"),
    "cataclysm:acropolis": ("cataclysm:scylla", "Scylla"),
    "cataclysm:abandoned_spire": ("cataclysm:aptrgangr", "Aptrgangr"),
    "bosses_of_mass_destruction:void_blossom": ("bosses_of_mass_destruction:void_blossom", "Void Blossom"),
    "graveyard:lich_prison": ("graveyard:lich", "Corrupted Champion"),
    "cataclysm:amethyst_nest": ("cataclysm:amethyst_crab", "Amethyst Crab"),
    "netherman:mansion_nether": ("netherman:azazel", "The Divine Chariot Azazel"),
    "netherman:maze": ("netherman:azazel_human", "The True Azazel"),
    "hadean_breathe:enforcer_arena": ("hadean_breathe:hadean_enforcer", "Hadean Enforcer"),
    "bosses_of_miracle:dojo_ronin_kenji": ("bosses_of_miracle:kenji_the_blade_master", "Kenji the Blade Master"),
    "block_factorys_bosses:dragon_tower": ("block_factorys_bosses:infernal_dragon", "Ashlord, the Infernal Dragon"),
    "block_factorys_bosses:kraken_ship": ("block_factorys_bosses:kraken", "Nerakyss, the Kraken"),
    "block_factorys_bosses:yeti_hideout": ("block_factorys_bosses:yeti", "Skor, the Yeti"),
    "block_factorys_bosses:sandworm_nest": ("block_factorys_bosses:sandworm", "Sirok, the Sandworm"),
    "block_factorys_bosses:underworld_arena": ("block_factorys_bosses:underworld_knight", "Helvar, the Underworld Knight"),
    "ember_and_icicle:cryos_technomantic_vault": ("ember_and_icicle:ice_sentinel", "Ice Sentinel"),
    "ember_and_icicle:emberbound_cathedral": ("ember_and_icicle:fire_gargoyle", "Fire Gargoyle"),
    "nightfall_invade:ancient_church": ("nightfall_invade:arterius", "Arterius, the Last Watcher"),
    "nightfall_invade:gate_of_disaster": ("nightfall_invade:scarlet_hunter", "Brad, the Scarlet Hunter"),
}


def qid(*key):
    # FTB Quests parses ids as signed 64-bit hex: keep the top bit clear or it replaces the id (and
    # players would lose progress on every re-generate).
    return f"{int(hashlib.md5('/'.join(key).encode()).hexdigest()[:16], 16) & 0x7FFFFFFFFFFFFFFF:016X}"


def snbt(v, ind=0):
    pad = "\t" * ind
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, float):
        return f"{v}d"
    if isinstance(v, int):
        return str(v)
    if isinstance(v, str):
        return json.dumps(v, ensure_ascii=False)
    if isinstance(v, list):
        if not v:
            return "[ ]"
        return "[\n" + "\n".join(pad + "\t" + snbt(x, ind + 1) for x in v) + "\n" + pad + "]"
    if isinstance(v, dict):
        return "{\n" + "\n".join(f"{pad}\t{k}: {snbt(x, ind + 1)}" for k, x in v.items()) + "\n" + pad + "}"
    raise TypeError(v)


def item(key, rid, count=1):
    return {"id": qid(key, rid, "reward"), "type": "item", "item": {"id": rid, "Count": 1}, "count": count}


def xp(key, levels):
    return {"id": qid(key, "xp"), "type": "xp_levels", "xp_levels": levels}


def quest(key, title, x, y, tasks, rewards, desc, deps=(), shape=None, optional=False, size=None):
    q = {"id": qid(key), "title": title, "x": float(x), "y": float(y), "description": desc,
         "dependencies": list(deps), "tasks": tasks, "rewards": rewards}
    if shape:
        q["shape"] = shape
    if size:
        q["size"] = float(size)
    if optional:
        q["optional"] = True
    return q


def main():
    landmarks = {l["region"]: l for l in PLAN["landmarks"]}
    custom = {c["id"]: c for c in PLAN["custom_landmarks"]}
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    os.makedirs(os.path.join(OUT, "chapters"))
    prev_boss = None
    total = 0
    for order, region in enumerate(ORDER + ["endgame"]):
        quests = []
        if region == "endgame":
            title, blurb, icon, weapon = ("The Elden Throne", "Trận cuối: Radagon of the Golden Order.",
                                          "eldenring_core:malikeths_black_blade", "eldenring_core:malikeths_black_blade")
        else:
            title, blurb, icon, weapon = REGION[region]
        lm = landmarks[region]
        lm_id = lm["structure"].split("/", 1)[1]
        lm_pos = custom.get(lm_id, {}).get("pos", lm["arena"])
        boss_name = BOSS_NAME[lm["boss"]]
        # --- main branch
        arrive_tasks = ([{"id": qid(region, "arrive", "t"), "type": "biome", "biome": f"#eldenring_core:region/{region}"}]
                        if region != "endgame" else
                        [{"id": qid(region, "arrive", "t"), "type": "structure", "structure": lm["structure"]}])
        arrive = quest(f"{region}/arrive", f"Đặt chân tới {title}", 0, 0, arrive_tasks,
                       [xp(f"{region}/arrive", 2 + order)],
                       [blurb, "", "Mục tiêu: đi tới vùng này."], deps=[prev_boss] if prev_boss else [],
                       shape="hexagon", size=1.5)
        find = quest(f"{region}/landmark", f"Khám phá {LANDMARK_NAME.get(lm_id, lm_id)}", 2.5, 0,
                     [{"id": qid(region, "landmark", "t"), "type": "structure", "structure": lm["structure"]}],
                     [item(f"{region}/landmark", "eldenring_core:smithing_stone", 4 + 2 * order), xp(f"{region}/landmark", 3 + order)],
                     [f"Công trình chính của vùng, tọa độ khoảng X {lm_pos[0]}, Z {lm_pos[1]}.",
                      "Bên trong có nhiều rương loot."], deps=[arrive["id"]])
        boss = quest(f"{region}/boss", f"Hạ {boss_name}", 5, 0,
                     [{"id": qid(region, "boss", "t"), "type": "kill", "entity": lm["boss"], "value": 1}],
                     [item(f"{region}/boss", weapon), item(f"{region}/boss", "eldenring_core:somber_smithing_stone", 2 + order // 2),
                      xp(f"{region}/boss", 8 + 2 * order)],
                     [f"Boss chính của {title}. Đấu trường ở X {lm['arena'][0]}, Z {lm['arena'][1]}.",
                      "Hạ boss này để mở vùng tiếp theo."], deps=[find["id"]], shape="gear", size=2.0)
        quests += [arrive, find, boss]
        # --- side branch (optional)
        if region != "endgame":
            side = [u for u in PLAN["unique"] if u.get("boss") and
                    (u["region"] == region or (u["region"] == "ocean" and u.get("near") == region))]
            for i, u in enumerate(side):
                sid = u["id"]
                pos = u.get("pos") or [0, 0]
                x, y = (i % 6) * 1.5 - 1.0, 2.5 + (i // 6) * 1.5
                if sid in SIDE_BOSS:
                    ent, name = SIDE_BOSS[sid]
                    task = {"id": qid(region, sid, "t"), "type": "kill", "entity": ent, "value": 1}
                    ttl, what = f"Hạ {name}", "Boss phụ"
                else:
                    task = {"id": qid(region, sid, "t"), "type": "structure", "structure": sid}
                    ttl, what = f"Khám phá {sid.split(':')[1].replace('_', ' ').title()}", "Dungeon phụ"
                where = "dưới lòng đất" if u.get("terrain") == "underground" else "trên mặt đất"
                quests.append(quest(f"{region}/side/{sid}", ttl, x, y, [task],
                                    [item(f"{region}/{sid}", "eldenring_core:smithing_stone", 2 + order), xp(f"{region}/{sid}", 3 + order)],
                                    [f"{what} (không bắt buộc), {where}, khoảng X {pos[0]}, Z {pos[1]}."],
                                    deps=[arrive["id"]], optional=True, shape="diamond"))
        prev_boss = boss["id"]
        total += len(quests)
        chapter = {"id": qid("chapter", region), "group": "", "order_index": order, "filename": region,
                   "title": title, "icon": icon, "default_quest_shape": "", "default_hide_dependency_lines": False,
                   "quests": quests}
        with open(os.path.join(OUT, "chapters", region + ".snbt"), "w", encoding="utf-8", newline="\n") as f:
            f.write(snbt(chapter) + "\n")
    data = {"version": 13, "title": "Hành trình Lands Between", "default_reward_team": False,
            "default_consume_items": False, "default_autoclaim_rewards": "disabled", "default_quest_shape": "circle",
            "default_quest_disable_jei": False, "emergency_items_cooldown": 300, "drop_loot_crates": False,
            "disable_gui": False, "grid_scale": 0.5, "pause_game": False, "lock_message": "",
            "progression_mode": "linear", "detection_delay": 20}
    with open(os.path.join(OUT, "data.snbt"), "w", encoding="utf-8", newline="\n") as f:
        f.write(snbt(data) + "\n")
    print(f"FTB Quests: {len(ORDER) + 1} chương, {total} nhiệm vụ -> {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    main()
