"""Generate the Lands Between structure datapack files from scripts/structure_plan.json.

    python scripts/gen_structure_worldgen.py            # write files, fill missing unique positions
    python scripts/gen_structure_worldgen.py --check    # only report what would change

Reads the pinned mod jars from the Gradle cache (run `gradlew runServer -Pmodpack` once so they
are downloaded). Writes into modpack/overrides/config/openloader/data/eldenring_worldgen/data:

* eldenring_core/tags/worldgen/biome/region/<region>.json  - surface + cave biomes of each region
* unique structures: one structure_set each (eldenring_core:unique/...) with the
  "eldenring_core:fixed" placement at the planned position; they are removed from the mod's own
  structure_set (an emptied set gets a fixed placement with no positions, so it never places)
* minor structures: biome tag limited to the listed regions (replace=true)
* disabled structures: empty biome set
A structure whose biome tag is shared with other structures, or whose biomes are written inline,
gets its own tag (eldenring_core:structure/...) and a copy of its structure JSON pointing to it.
"""
import argparse
import glob
import hashlib
import json
import math
import os
import re
import sys
import zipfile
from collections import Counter, defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLAN = os.path.join(ROOT, "scripts", "structure_plan.json")
MANIFEST = os.path.join(ROOT, "scripts", "structure_worldgen_manifest.json")
DATA = os.path.join(ROOT, "modpack", "overrides", "config", "openloader", "data", "eldenring_worldgen", "data")
MODS = os.path.join(ROOT, "modpack", "mods.json")
CACHE = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "modules-2", "files-2.1", "maven.modrinth")

# Vanilla structures are not inside any mod jar.
VANILLA = {
    "minecraft:mansion": {"biomes": "#minecraft:has_structure/woodland_mansion", "set": "minecraft:woodland_mansions",
                                   "set_json": {"structures": [{"structure": "minecraft:mansion", "weight": 1}],
                                                "placement": {"type": "minecraft:random_spread", "salt": 10387319, "spacing": 80, "separation": 20,
                                                              "spread_type": "triangular"}}},
    "minecraft:pillager_outpost": {"biomes": "#minecraft:has_structure/pillager_outpost"},
}


# --------------------------------------------------------------------------- biome layout
# Python port of LandsBetweenBiomeSource#getNoiseBiome (surface part) used to pick positions.
def _layout():
    """Region ellipses from scripts/structure_plan.json (the single source; Java reads them from the
    dimension JSON "layout"), plus the wrap tile size ("layout_tile")."""
    plan = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "structure_plan.json"), encoding="utf-8"))
    ells = [(name, r["center"][0], r["center"][1], r["radius"][0], r["radius"][1])
            for name, r in plan["regions"].items() if r.get("center")]
    return ells, float(plan.get("layout_tile", 8192)), plan.get("wild", True)


ELLIPSES, TILE, WILD = _layout()


def wrap_tile(c, size=None):
    size = size or TILE
    half = size * 0.5
    s = math.fmod(c + half, size)
    if s < 0:
        s += size
    return s - half


def region_at(x, z):
    """Return (region or None for ocean, score, is_coast)."""
    bx = wrap_tile(math.floor(x / 4) * 4.0)
    bz = wrap_tile(math.floor(z / 4) * 4.0)
    wx = bx + math.sin(bz * 0.0028) * 140.0 + math.cos(bz * 0.0072) * 55.0
    wz = bz + math.cos(bx * 0.0028) * 140.0 + math.sin(bx * 0.0072) * 55.0
    best, chosen = 0.0, None
    for name, cx, cz, rx, rz in ELLIPSES:
        dx, dz = (wx - cx) / rx, (wz - cz) / rz
        s = 1.0 - math.sqrt(dx * dx + dz * dz)
        if s > best:
            best, chosen = s, name
    coast = not WILD and chosen in ("limgrave", "liurnia") and best < 0.065   # no coast rim next to wild land
    return chosen, best, coast


def good_spot(region, x, z, margin=48):
    for dx in (-margin, 0, margin):
        for dz in (-margin, 0, margin):
            r, s, coast = region_at(x + dx, z + dz)
            if r != region or coast or s < 0.12:
                return False
    r, s, _ = region_at(x, z)
    return 0.18 <= s <= 0.70


def pick_positions(plan, log):
    regions = plan["regions"]
    items = plan["unique"] + plan.get("custom_landmarks", [])
    for c in plan.get("custom_landmarks", []):
        if c.get("main") and not c.get("pos"):
            c["pos"] = list(regions[c["region"]]["center"])
    taken = defaultdict(list)
    for u in items:
        if u.get("pos"):
            taken[u["region"]].append(tuple(u["pos"]))
    for u in items:
        if u.get("pos"):
            continue
        if u["region"] == "ocean":
            u["pos"] = ocean_spot(regions[u["near"]]["center"])
            log.append(f"  {u['id']}: {u['pos']} (biển ngoài khơi {u['near']})")
            continue
        reg = regions[u["region"]]
        cx, cz = reg["center"]
        rx, rz = reg["radius"]
        cands = [(x, z) for x in range(cx - rx, cx + rx + 1, 16) for z in range(cz - rz, cz + rz + 1, 16)
                 if math.hypot(x - cx, z - cz) >= 220 and good_spot(u["region"], x, z)]
        seeds = [(cx, cz)] + taken[u["region"]]
        best, bestd = None, -1.0
        for c in cands:
            d = min(math.hypot(c[0] - s[0], c[1] - s[1]) for s in seeds)
            # farthest-point sampling, but prefer staying near the middle of the region
            score = min(d, 420) - 0.08 * math.hypot(c[0] - cx, c[1] - cz)
            if score > bestd:
                best, bestd = c, score
        if best is None:
            raise SystemExit(f"Không tìm được vị trí cho {u['id']} trong {u['region']}")
        mind = min(math.hypot(best[0] - s[0], best[1] - s[1]) for s in seeds)
        u["pos"] = [best[0], best[1]]
        taken[u["region"]].append(best)
        log.append(f"  {u['id']}: {u['pos']} (cách công trình gần nhất {mind:.0f} block)")


def ocean_spot(center):
    cx, cz = center
    x = cx
    while region_at(x, cz)[0] is not None:
        x -= 16
    return [x - 260, cz]


# --------------------------------------------------------------------------- jar data
def sj(raw):
    t = raw.decode("utf-8", "replace")
    t = re.sub(r"(?m)^\s*//.*$", "", t)
    t = re.sub(r",(\s*[}\]])", r"\1", t)
    try:
        return json.loads(t)
    except Exception:
        return None


def load_jars():
    mods = json.load(open(MODS, encoding="utf-8"))["mods"]
    structures, sets = {}, {}
    global TERRALITH_NOISE
    missing = []
    for m in mods:
        if m.get("source") == "curseforge":
            jars = glob.glob(os.path.join(os.path.dirname(CACHE), "curse.maven", f'{m["slug"]}-{m["project_id"]}', m["version_id"], "*", "*.jar"))
        else:
            jars = glob.glob(os.path.join(CACHE, m["project_id"], m["version_id"], "*", "*.jar"))
        jars = [j for j in jars if not j.endswith("-sources.jar")]
        if not jars:
            # Epic Fight / GeckoLib are fetched by slug, client-only mods are skipped on runServer;
            # none of them add structures.
            if m["slug"] not in ("epic-fight", "geckolib") and m.get("server") != "unsupported":
                missing.append(m["slug"])
            continue
        z = zipfile.ZipFile(jars[0])
        for n in z.namelist():
            if n == "data/minecraft/worldgen/noise_settings/overworld.json":
                TERRALITH_NOISE = sj(z.read(n))
            if n == "data/minecraft/dimension/overworld.json" and m["slug"] == "terralith":
                TERRALITH_BIOMES[:] = [sj(z.read(n))["generator"]["biome_source"]]
            tg = re.match(r"data/([^/]+)/tags/worldgen/biome/(.+)\.json$", n)
            if tg:
                d = sj(z.read(n))
                if d:
                    BIOME_TAGS.setdefault(f"{tg.group(1)}:{tg.group(2)}", []).extend(d.get("values", []))
            lm_ = re.match(r"data/([^/]+)/loot_modifiers/(.+)\.json$", n)
            if lm_:
                MOD_LOOT_MODIFIERS[f"{lm_.group(1)}:{lm_.group(2)}"] = sj(z.read(n))
            bm = re.match(r"data/([^/]+)/worldgen/biome/(.+)\.json$", n)
            if bm:
                MOD_BIOMES[f"{bm.group(1)}:{bm.group(2)}"] = sj(z.read(n))
            mm = re.match(r"data/([^/]+)/worldgen/(structure|structure_set)/(.+)\.json$", n)
            if mm:
                d = sj(z.read(n))
                if d is not None:
                    (structures if mm.group(2) == "structure" else sets)[f"{mm.group(1)}:{mm.group(3)}"] = d
    return structures, sets, missing


TERRALITH_NOISE = None
TERRALITH_BIOMES = []  # Terralith's overworld multi_noise biome source (its ~95 biomes on its own climate)
MOD_BIOMES = {}  # every biome JSON found in the pinned jars
MOD_LOOT_MODIFIERS = {}  # every Forge global loot modifier JSON found in the pinned jars
BIOME_TAGS = {}  # biome tag id -> values, merged from vanilla and every pinned jar (originals, not our overrides)
VANILLA_JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")


def load_vanilla_tags():
    if not os.path.exists(VANILLA_JAR):
        return
    z = zipfile.ZipFile(VANILLA_JAR)
    for n in z.namelist():
        m = re.match(r"data/minecraft/tags/worldgen/biome/(.+)\.json$", n)
        if m:
            BIOME_TAGS.setdefault("minecraft:" + m.group(1), []).extend(json.loads(z.read(n)).get("values", []))


def resolve_biomes(entry, seen=None):
    """Biome ids behind a structure's "biomes" field (id, #tag or list), following nested tags."""
    seen = seen if seen is not None else set()
    if isinstance(entry, list):
        out = set()
        for e in entry:
            out |= resolve_biomes(e, seen)
        return out
    if isinstance(entry, dict):
        entry = entry.get("id", "")
    if not isinstance(entry, str):
        return set()
    if entry.startswith("#"):
        tag = entry[1:]
        if tag in seen:
            return set()
        seen.add(tag)
        return resolve_biomes(BIOME_TAGS.get(tag, []), seen)
    return {entry}


def data_path(kind, rid):
    if ":" not in rid:
        rid = "minecraft:" + rid
    ns, path = rid.split(":", 1)
    return os.path.join(DATA, ns, *kind.split("/"), *path.split("/")) + ".json"


# --------------------------------------------------------------------------- main
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    plan = json.load(open(PLAN, encoding="utf-8"))
    structures, sets, missing = load_jars()
    if missing:
        print("Thiếu jar trong cache Gradle (chạy gradlew runServer -Pmodpack trước):", ", ".join(missing))
    for sid, v in VANILLA.items():
        structures[sid] = {"biomes": v["biomes"], "_vanilla": True}
        if "set" in v:
            sets[v["set"]] = v["set_json"]
    member = defaultdict(list)
    for set_id, s in sets.items():
        for e in s.get("structures", []):
            member[e["structure"]].append(set_id)
    tag_users = Counter(s.get("biomes") for s in structures.values() if isinstance(s.get("biomes"), str))

    uniques = {u["id"]: u for u in plan["unique"]}
    minors = plan["minor"]
    disabled = set(plan["disabled"])
    surface = set(plan.get("surface", []))
    managed = set(uniques) | set(minors) | disabled
    unknown = sorted(i for i in managed if i not in structures)
    if unknown:
        raise SystemExit("ID không có trong jar nào: " + ", ".join(unknown))

    log = []
    # Schematic landmarks (custom_landmarks, main=true) take the region centre; the mod structure that
    # stood there goes back to being an ordinary unique at a freshly picked spot.
    custom = {c["id"]: c for c in plan.get("custom_landmarks", [])}
    custom_index = {}
    for cid, c in custom.items():
        ip = os.path.join(DATA, "eldenring_core", "landmark_tiles", cid, "index.json")
        if not os.path.exists(ip):
            raise SystemExit(f"Thiếu {ip}: chạy python scripts/landmark_tiles.py trước")
        custom_index[cid] = json.load(open(ip, encoding="utf-8"))
    main_regions = {c["region"]: c for c in custom.values() if c.get("main")}
    for u in plan["unique"]:
        if u.get("kind") == "landmark" and u["region"] in main_regions:
            u["kind"] = "dungeon"
            u.pop("pos", None)
            u.pop("pad_radius", None)
    for lm in plan.get("landmarks", []):
        c = main_regions.get(lm["region"])
        if c:
            sx, _, sz = custom_index[c["id"]]["size"]
            cx, cz = plan["regions"][c["region"]]["center"]
            lm["structure"] = "eldenring_core:landmark/" + c["id"]
            lm["arena"] = [cx, cz + sz // 2 + 60]
    pick_positions(plan, log)

    out = {}
    regions = plan["regions"]
    for name, reg in regions.items():
        if name == "ocean":
            continue
        # region/<r>: surface + cave biome. Cave biomes are shared between regions (and also
        # returned for any ground below Y=32, e.g. Liurnia's lakes), so surface structures use
        # region_surface/<r> to keep them out of the neighbouring region.
        out[data_path("tags/worldgen/biome", f"eldenring_core:region/{name}")] = {
            "replace": True, "values": reg["biomes"] + [reg["cave"]]}
        out[data_path("tags/worldgen/biome", f"eldenring_core:region_surface/{name}")] = {
            "replace": True, "values": list(reg["biomes"])}

    # Lands Between terrain = Terralith's overworld terrain with flat pads under the surface
    # landmarks (eldenring_core:terrain_pads); the dimension uses these noise settings.
    if TERRALITH_NOISE is None:
        raise SystemExit("Không tìm thấy noise_settings/overworld.json trong jar Terralith")
    # Surface landmarks get a full-depth pad; underground ones get a shallow pad (depth 24) so the
    # ground above their entrance is dry land while the caves they need further down stay intact.
    pads = []
    for u in plan["unique"]:
        terrain = u.get("terrain", "surface")
        if terrain not in ("surface", "underground") or "pad_y" not in regions.get(u["region"], {}):
            continue
        # "y" is only the lowest allowed level (sea level 63 + 3): the pad takes the terrain's own
        # height at the landmark in game, so it never becomes a mesa or a pit.
        pad = {"x": u["pos"][0], "z": u["pos"][1], "y": max(66, regions[u["region"]].get("lava_level", 0) + 3),
               "radius": u.get("pad_radius", 48 if terrain == "surface" else 24)}
        if terrain == "underground":
            pad["depth"] = 24
        if "pad_max_y" in u:
            pad["max_y"] = u["pad_max_y"]
        pads.append(pad)
    for cid, c in custom.items():
        if "y" in c or c.get("lift"):
            continue  # floating build: leave the ground below as it is
        sx, _, sz = custom_index[cid]["size"]
        pads.append({"x": c["pos"][0], "z": c["pos"][1], "y": max(66, regions[c["region"]].get("lava_level", 0) + 3),
                     "radius": max(sx, sz) // 2 + 12})
    # Boss arenas next to the region landmarks: flat ground for the arena, built in game by
    # LandmarkArenaManager from data/eldenring_core/landmark_arenas/<region>.json.
    for lm in plan.get("landmarks", []):
        ax, az = lm["arena"]
        cust = custom.get(lm["structure"].split("/", 1)[-1]) if lm["structure"].startswith("eldenring_core:landmark/") else None
        pad_reg = lm["region"] if lm["region"] in regions else lm.get("pad_region")   # endgame arena stands in Altus
        if pad_reg in regions and not (cust and ("y" in cust or cust.get("lift"))):
            # arenas on a floating build stand on the build itself (heightmap), no ground pad
            pads.append({"x": ax, "z": az, "y": max(66, regions[pad_reg].get("lava_level", 0) + 3), "radius": 22})
        out[data_path("landmark_arenas", "eldenring_core:" + lm["region"])] = {
            "boss": lm["boss"], "x": ax, "z": az, "floor": lm["floor"], "trim": lm["trim"],
            "landmark": lm["structure"], **({"end_portal": True} if lm.get("end_portal") else {})}
    noise = json.loads(json.dumps(TERRALITH_NOISE))
    router = noise["noise_router"]
    router["final_density"] = {"type": "eldenring_core:terrain_pads",
                               "base": TERRALITH_NOISE["noise_router"]["final_density"], "pads": pads}
    # Aquifers and surface rules read the preliminary surface from initial_density_without_jaggedness
    # (threshold ~0.39). Pad it too, or the aquifer still sees the old mountain/sea floor and floods
    # the flattened ground with water. lift 5 puts the 0.39 crossing at the pad level.
    router["initial_density_without_jaggedness"] = {
        "type": "eldenring_core:terrain_pads",
        "base": TERRALITH_NOISE["noise_router"]["initial_density_without_jaggedness"],
        "pads": pads, "threshold": 0.390625, "lift": 5}
    # Underground layers (plan "underground_layers"): the stone of a region between min_y and max_y
    # becomes another rock (Gelmir: a Nether-like underworld of netherrack, basalt and blackstone).
    # Surface rules visit every default-block (stone) position, so this runs right after the bedrock
    # rule and before the surface/deepslate rules; air, water and lava are never touched.
    layer_rules = []
    for region, layer in plan.get("underground_layers", {}).items():
        reg = regions[region]
        biomes = list(reg["biomes"]) + ([reg["cave"]] if reg.get("cave") else [])
        def block(name):
            return {"type": "minecraft:block", "result_state": {"Name": name}}
        def noise_band(noise, lo, hi, name):
            return {"type": "minecraft:condition", "if_true": {"type": "minecraft:noise_threshold", "noise": noise,
                    "min_threshold": lo, "max_threshold": hi}, "then_run": block(name)}
        def y_above(y):
            return {"type": "minecraft:y_above", "anchor": {"absolute": y}, "surface_depth_multiplier": 0,
                    "add_stone_depth": False}
        seq = [noise_band(n, lo, hi, b) for n, lo, hi, b in layer.get("veins", [])]
        seq.append(block(layer["block"]))
        layer_rules.append({"type": "minecraft:condition",
                            "if_true": {"type": "minecraft:biome", "biome_is": biomes},
                            "then_run": {"type": "minecraft:condition", "if_true": y_above(layer["min_y"]),
                                         "then_run": {"type": "minecraft:condition",
                                                      "if_true": {"type": "minecraft:not", "invert": y_above(layer["max_y"] + 1)},
                                                      "then_run": {"type": "minecraft:sequence", "sequence": seq}}}})
    if layer_rules:
        rules = noise["surface_rule"]["sequence"]
        noise["surface_rule"]["sequence"] = rules[:1] + layer_rules + rules[1:]
        log.append(f"  tầng ngầm: {', '.join(plan['underground_layers'])}")
    out[data_path("worldgen/noise_settings", "eldenring_core:lands_between")] = noise
    # Biome patches: the land around each landmark gets one biome of its region (plan field
    # "biome", default = the region's first biome), so the structure sits in a matching scene.
    dim_path = data_path("dimension", "eldenring_core:lands_between")
    dim = json.load(open(dim_path, encoding="utf-8"))
    patches = []
    for u in plan["unique"]:
        reg = regions.get(u["region"], {})
        sea = u["region"] == "ocean"   # with "wild" biomes the open sea is no longer ocean-biome everywhere
        if not reg.get("biomes") or (u.get("terrain", "surface") not in ("surface", "underground") and not sea):
            continue
        biome = u.get("biome", reg["biomes"][0])
        if biome not in reg["biomes"]:
            raise SystemExit(f"{u['id']}: biome {biome} không thuộc vùng {u['region']}")
        radius = (u.get("pad_radius", 48) if u.get("terrain", "surface") == "surface" else 24) + 48 + 24
        patches.append({"x": u["pos"][0], "z": u["pos"][1], "radius": radius, "biome": biome})
    for cid, c in custom.items():
        if c["region"] not in regions or not regions[c["region"]].get("biomes"):
            continue
        sx, _, sz = custom_index[cid]["size"]
        patches.append({"x": c["pos"][0], "z": c["pos"][1], "radius": max(sx, sz) // 2 + 60,
                        "biome": c.get("biome", regions[c["region"]]["biomes"][0])})
    dim["generator"]["biome_source"]["patches"] = patches
    dim["generator"]["biome_source"]["layout"] = [{"name": n, "x": x, "z": z, "rx": rx, "rz": rz} for n, x, z, rx, rz in ELLIPSES]
    dim["generator"]["biome_source"]["tile"] = TILE
    # Land outside the seven regions follows the climate noise (Terralith's overworld parameter list)
    # instead of carrying the "ocean" biome over dry hills. Plan "wild": false turns it off.
    if plan.get("wild", True):
        # Terralith's own biome list: the terrain here IS Terralith's noise, so its biomes fit the land.
        # Region biomes are left out so a patch of e.g. moonlight_valley in the wilds does not show the
        # "LIURNIA" title, change difficulty or grow Liurnia's decorations; the climate neighbours fill in.
        own = set()
        for r in regions.values():
            own |= set(r.get("biomes", [])) | ({r["cave"]} if r.get("cave") else set())
        own -= set(regions.get("ocean", {}).get("biomes", []))
        if TERRALITH_BIOMES:
            src = TERRALITH_BIOMES[0]
            dim["generator"]["biome_source"]["wild"] = {**src, "biomes": [b for b in src["biomes"] if b["biome"] not in own]}
        else:
            dim["generator"]["biome_source"]["wild"] = {"type": "minecraft:multi_noise", "preset": "minecraft:overworld"}
    else:
        dim["generator"]["biome_source"].pop("wild", None)
    # Region biome layout (main / sub1 / sub2 / cave) comes from the plan too.
    for name, reg in regions.items():
        for b in list(reg.get("biomes", [])) + ([reg["cave"]] if reg.get("cave") else []):
            if not b.startswith("minecraft:") and b not in MOD_BIOMES:
                raise SystemExit(f"Vùng {name}: không có biome {b} trong các jar (thiếu mod?)")
    dim_keys = {"limgrave": "limgrave", "liurnia": "liurnia", "caelid": "caelid", "altus": "altus_plateau",
                "gelmir": "mt_gelmir", "giants": "mountaintops", "haligtree": "haligtree"}
    for name, key in dim_keys.items():
        reg = regions[name]
        dim["generator"]["biome_source"][key] = {"main": reg["biomes"][0], "sub1": reg["biomes"][1],
                                                 "sub2": reg["biomes"][2], "cave": reg["cave"]}
    # Biome overrides: a copy of the mod's biome with "effects" merged (atmosphere, display only)
    # and extra placed features appended per generation step (e.g. Gelmir lava falls).
    effects_all = plan.get("biome_effects", {})
    features_add = plan.get("biome_features_add", {})
    for biome in sorted(set(effects_all) | set(features_add) | set(plan.get("biome_overrides", {}))):
        if biome not in MOD_BIOMES:
            raise SystemExit(f"biome override: không có biome {biome} trong các jar")
        b = json.loads(json.dumps(MOD_BIOMES[biome]))
        b["effects"].update(effects_all.get(biome, {}))
        b.update(plan.get("biome_overrides", {}).get(biome, {}))
        for step, ids in features_add.get(biome, {}).items():
            steps = b.setdefault("features", [])
            while len(steps) <= int(step):
                steps.append([])
            steps[int(step)] = list(steps[int(step)]) + [i for i in ids if i not in steps[int(step)]]
        out[data_path("worldgen/biome", biome)] = b
    # Plan "disabled_placed_features": the placed feature is kept but never placed (count 0).
    for fid in plan.get("disabled_placed_features", []):
        out[data_path("worldgen/placed_feature", fid)] = {"feature": fid, "placement": [{"type": "minecraft:count", "count": 0}]}
    # Plan "disabled_loot_modifiers" (namespace prefixes or ids): a copy with a 0% chance condition, so
    # e.g. End Remastered eyes no longer drop from vanilla chests/mobs and only come from the boss quests.
    off = plan.get("disabled_loot_modifiers", [])
    n_off = 0
    for mid, mod in sorted(MOD_LOOT_MODIFIERS.items()):
        if mod is None or not any(mid == o or mid.startswith(o.rstrip(":") + ":") for o in off):
            continue
        copy = dict(mod)
        copy["conditions"] = [{"condition": "minecraft:random_chance", "chance": 0.0}]
        out[data_path("loot_modifiers", mid)] = copy
        n_off += 1
    if off:
        log.append(f"  {n_off} loot modifier bị tắt ({', '.join(off)})")
    for region, palette in plan.get("region_palettes", {}).items():
        out[data_path("region_palettes", "eldenring_core:" + region)] = {"replace": palette}
    for fid, f in plan.get("features", {}).items():
        out[data_path("worldgen/configured_feature", fid)] = f["configured"]
        out[data_path("worldgen/placed_feature", fid)] = dict(f["placed"], feature=fid)
    log.append(f"  {len(effects_all)} biome đổi màu/không khí, {len(features_add)} biome thêm feature")
    out[dim_path] = dim
    log.append(f"  {len(patches)} vùng biome quanh công trình cố định")
    n_under = sum(1 for p in pads if "depth" in p)
    log.append(f"  {len(pads) - n_under} nền đất cho công trình trên mặt đất, {n_under} nền nông phía trên công trình ngầm")

    def underground(sid, st):
        if st.get("step") == "underground_structures" or "underground" in sid or "mineshaft" in sid:
            return True
        start = st.get("start_height")
        return isinstance(start, dict) and "project_start_to_heightmap" not in st

    def target_values(sid):
        if sid in disabled:
            return []
        if sid in uniques:
            r = uniques[sid]["region"]
            return list(regions["ocean"]["biomes"]) if r == "ocean" else [f"#eldenring_core:region/{r}"]
        kind = "region" if underground(sid, structures[sid]) else "region_surface"
        return [f"#eldenring_core:{kind}/{r}" for r in minors[sid]]

    patches = plan.get("json_patch", {})

    # Roaming (plan "roam", default on): besides its fixed spot, every structure that is not a region's
    # main boss build also spawns at random like in a normal world, in the wild lands between the regions,
    # but only in biomes its own mod allows (ships in oceans, desert ruins in deserts...).
    load_vanilla_tags()
    region_biomes = set()
    for r in regions.values():
        region_biomes |= set(r.get("biomes", [])) | ({r["cave"]} if r.get("cave") else set())
    wild = {b["biome"] for b in (TERRALITH_BIOMES[0]["biomes"] if TERRALITH_BIOMES else [])} - region_biomes
    main_builds = {lm["structure"] for lm in plan.get("landmarks", [])} |                   {u["id"] for u in plan["unique"] if u.get("kind") == "landmark"}
    roaming = set()
    if plan.get("roam", True):
        roaming = (set(minors) | {sid for sid in uniques if sid not in main_builds and uniques[sid]["region"] != "the_end"})

    def wild_values(sid):
        if sid not in roaming:
            return []
        return sorted(resolve_biomes(structures[sid].get("biomes")) & wild)

    stale_tags = set()
    n_roam = 0
    for sid in sorted(managed):
        st = structures[sid]
        values = target_values(sid)
        extra = wild_values(sid)
        if extra:
            values = values + extra
            n_roam += 1
        biomes = st.get("biomes")
        exclusive = isinstance(biomes, str) and biomes.startswith("#") and tag_users[biomes] == 1
        # A unique structure gets one attempt, so a random spawn_chance must not veto it.
        force_spawn = sid in uniques and isinstance(st.get("spawn_chance"), (int, float)) and st["spawn_chance"] < 1
        needs_json = sid in surface or force_spawn or sid in patches
        if exclusive or st.get("_vanilla"):
            out[data_path("tags/worldgen/biome", biomes[1:])] = {"replace": True, "values": values}
        else:
            own = "eldenring_core:structure/" + sid.replace(":", "/")
            out[data_path("tags/worldgen/biome", own)] = {"replace": True, "values": values}
            needs_json = True
            if isinstance(biomes, str) and biomes.startswith("#"):
                stale_tags.add(biomes[1:])
        if needs_json and not st.get("_vanilla"):
            copy = {k: v for k, v in st.items()}
            if not exclusive:
                copy["biomes"] = "#eldenring_core:structure/" + sid.replace(":", "/")
            if sid in surface:
                copy["start_height"] = {"absolute": 0}
                copy["project_start_to_heightmap"] = "WORLD_SURFACE_WG"
            if force_spawn:
                copy["spawn_chance"] = 1.0
            copy.update(patches.get(sid, {}))
            out[data_path("worldgen/structure", sid)] = copy

    # Structure sets: one fixed set per unique structure; strip uniques from their original sets.
    touched = set()
    for sid, u in uniques.items():
        salt = int(hashlib.md5(sid.encode()).hexdigest()[:7], 16)
        out[data_path("worldgen/structure_set", "eldenring_core:unique/" + sid.replace(":", "/"))] = {
            "structures": [{"structure": sid, "weight": 1}],
            "placement": {"type": "eldenring_core:fixed", "positions": [u["pos"]], "salt": salt,
                          # wide builds (big pad) keep ordinary structures further away than the default 7 chunks
                          **({"exclusion_chunks": u["exclusion_chunks"]} if u.get("exclusion_chunks") else
                             {"exclusion_chunks": u["pad_radius"] // 16 + 3} if u.get("pad_radius", 0) > 64 else {})}}
        touched.update(member.get(sid, []))
    for sid in sorted(roaming & set(uniques)):
        src = next((sets[x] for x in member.get(sid, []) if x in sets and sets[x].get("placement")), None)
        if not src or not wild_values(sid):
            continue
        placement = json.loads(json.dumps(src["placement"]))
        if placement.get("type") == "eldenring_core:fixed":
            continue
        placement["salt"] = (int(placement.get("salt", 0)) + 7919) % 2147483647   # not on the same grid as the mod's
        out[data_path("worldgen/structure_set", "eldenring_core:roam/" + sid.replace(":", "/"))] = {
            "structures": [{"structure": sid, "weight": 1}], "placement": placement}
    log.append(f"  {n_roam} công trình sinh thêm ngẫu nhiên ở vùng hoang dã ({len(wild)} biome hoang dã)")
    for set_id in sorted(touched):
        repo_file = data_path("worldgen/structure_set", set_id)
        base = json.load(open(repo_file, encoding="utf-8")) if os.path.exists(repo_file) and repo_file not in prev_manifest() else sets[set_id]
        keep = [e for e in base["structures"] if e["structure"] not in uniques]
        if keep:
            out[repo_file] = {**base, "structures": keep}
        else:
            # No structures left: the game drops a set with an empty list, so /locate never asks it.
            out[repo_file] = {"structures": [], "placement": {"type": "eldenring_core:fixed", "positions": []}}

    for cid, c in custom.items():
        sx, _, sz = custom_index[cid]["size"]
        st = {"type": "eldenring_core:landmark", "landmark": cid,
              "biomes": {"ocean": "#minecraft:is_ocean", "the_end": "#minecraft:is_end"}.get(
                  c["region"], "#eldenring_core:region/" + c["region"]),
              "step": "surface_structures", "spawn_overrides": {}, "terrain_adaptation": "none"}
        st.update({k: c[k] for k in ("y", "lift") if k in c})
        out[data_path("worldgen/structure", "eldenring_core:landmark/" + cid)] = st
        out[data_path("worldgen/structure_set", "eldenring_core:landmark/" + cid)] = {
            "structures": [{"structure": "eldenring_core:landmark/" + cid, "weight": 1}],
            "placement": {"type": "eldenring_core:fixed", "positions": [c["pos"]],
                          "salt": int(hashlib.md5(cid.encode()).hexdigest()[:7], 16),
                          "exclusion_chunks": int(math.hypot(sx, sz) / 2 + 15) // 16 + 4,  # half-diagonal: corners too
                          **({"any_dimension": True} if c["region"] == "the_end" else {})}}
    log.append(f"  {len(custom)} công trình schematic: " + ", ".join(f"{k}@{v['pos']}" for k, v in custom.items()))

    # Old repo overrides of shared tags that every user now bypasses.
    for tag in stale_tags:
        users = [s for s, st in structures.items() if st.get("biomes") == "#" + tag]
        if all(u in managed for u in users):
            p = data_path("tags/worldgen/biome", tag)
            if os.path.exists(p) and p not in out:
                out[p] = None

    # Files written by a previous run that are no longer produced.
    for p in prev_manifest():
        if p not in out:
            out[p] = None

    changes = 0
    for p, content in sorted(out.items()):
        rel = os.path.relpath(p, ROOT)
        if content is None:
            if os.path.exists(p):
                changes += 1
                print("xóa ", rel)
                if not args.check:
                    os.remove(p)
            continue
        text = json.dumps(content, indent=2, ensure_ascii=False) + "\n"
        old = open(p, encoding="utf-8").read() if os.path.exists(p) else None
        if old != text:
            changes += 1
            if not args.check:
                os.makedirs(os.path.dirname(p), exist_ok=True)
                open(p, "w", encoding="utf-8", newline="\n").write(text)
    if log:
        print("Tọa độ mới:")
        print("\n".join(log))
    if not args.check:
        json.dump(plan, open(PLAN, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
        open(PLAN, "a", encoding="utf-8").write("\n")
        written = sorted(os.path.relpath(p, ROOT).replace(os.sep, "/") for p, c in out.items() if c is not None)
        json.dump(written, open(MANIFEST, "w", encoding="utf-8"), indent=1)
    print(f"{len(uniques)} duy nhất, {len(minors)} phụ, {len(disabled)} tắt; {changes} file thay đổi"
          + (" (chỉ kiểm tra)" if args.check else ""))


_prev = None


def prev_manifest():
    global _prev
    if _prev is None:
        _prev = set()
        if os.path.exists(MANIFEST):
            _prev = {os.path.join(ROOT, *p.split("/")) for p in json.load(open(MANIFEST, encoding="utf-8"))}
    return _prev


if __name__ == "__main__":
    sys.exit(main())
