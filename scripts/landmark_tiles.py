"""Convert landmark schematics (.litematic / Sponge .schem) into chunk tiles for the
eldenring_core:landmark structure type (LandmarkStructure / LandmarkTilePiece).

    python scripts/landmark_tiles.py              # all landmarks of scripts/structure_plan.json "custom_landmarks"

A landmark is cut into 16x16 columns (one per chunk). In game each chunk reads only its own tile
from the datapack while it generates, so even a 5-million-block castle never sits in memory.

Output (generated, do not edit): <datapack>/data/eldenring_core/landmark_tiles/<id>/
    index.json          {"size": [sx, sy, sz], "ground": n, "tiles": [[tx, tz], ...]}
    <tx>_<tz>.nbt       gzip NBT {palette: [{Name, Properties}], pos: int[] (y<<8 | z<<4 | x), state: int[]}
"ground" = how many bottom layers are solid foundation; the structure is sunk by that much.
Blocks newer than 1.20.1 are remapped (litematic_to_schem.REMAP_1201, then unknown -> stone bricks).
Block entity contents are dropped (1.21 item data does not load in 1.20.1); surplus containers are
thinned out and the kept chests get a loot table per region (plan "landmark_loot"). Needs numpy.
"""
import gzip
import json
import os
import shutil
import struct
import sys
import zipfile

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from litematic_to_schem import REMAP_1201, read_nbt  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "modpack", "overrides", "config", "openloader", "data", "eldenring_worldgen", "data")
OUT = os.path.join(DATA, "eldenring_core", "landmark_tiles")
CLIENT_JAR = os.path.expanduser("~/.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar")
AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void"}

# 1.21+ blocks with no 1.20.1 equivalent in REMAP_1201: closest look-alike (state properties are kept;
# the game ignores the ones the new block does not have).
EXTRA_REMAP = {
    "minecraft:resin_block": "minecraft:orange_terracotta",
    "minecraft:resin_bricks": "minecraft:bricks",
    "minecraft:resin_brick_slab": "minecraft:brick_slab",
    "minecraft:resin_brick_stairs": "minecraft:brick_stairs",
    "minecraft:resin_brick_wall": "minecraft:brick_wall",
    "minecraft:chiseled_resin_bricks": "minecraft:chiseled_red_sandstone",
    "minecraft:iron_chain": "minecraft:chain",
    "minecraft:creaking_heart": "minecraft:dark_oak_log",
    "minecraft:pale_hanging_moss": "minecraft:hanging_roots",
    "minecraft:heavy_core": "minecraft:lodestone",
    "minecraft:cactus_flower": "minecraft:air",
    "minecraft:dried_ghast": "minecraft:skeleton_skull",
    "minecraft:potted_closed_eyeblossom": "minecraft:flower_pot",
    "minecraft:potted_open_eyeblossom": "minecraft:flower_pot",
    "minecraft:potted_pale_oak_sapling": "minecraft:potted_birch_sapling",
    "minecraft:oxidized_chiseled_copper": "minecraft:oxidized_cut_copper",
    "minecraft:waxed_chiseled_copper": "minecraft:waxed_cut_copper",
    "minecraft:oxidized_copper_grate": "minecraft:oxidized_cut_copper",
    "minecraft:waxed_copper_door": "minecraft:iron_door",
    "minecraft:short_grass": "minecraft:grass",
}

# Valuable blocks in imported builds -> same-colour decoration, so landmarks cannot be mined for riches.
VALUABLES = {
    "minecraft:gold_block": "minecraft:honeycomb_block",
    "minecraft:raw_gold_block": "minecraft:honeycomb_block",
    "minecraft:diamond_block": "minecraft:light_blue_concrete",
    "minecraft:emerald_block": "minecraft:lime_concrete",
    "minecraft:iron_block": "minecraft:smooth_quartz",
    "minecraft:raw_iron_block": "minecraft:smooth_quartz",
    "minecraft:netherite_block": "minecraft:black_concrete",
    "minecraft:lapis_block": "minecraft:blue_concrete",
    "minecraft:beacon": "minecraft:sea_lantern",
}


def remap(name, known):
    """1.21+ id -> 1.20.1 id (None when nothing fits)."""
    name = REMAP_1201.get(name, name)
    name = EXTRA_REMAP.get(name, name)
    name = VALUABLES.get(name, name)
    if name in known or name in AIR:
        return name
    if "copper_bulb" in name:
        return "minecraft:glowstone"
    for old, new in (("pale_oak", "birch"), ("copper_trapdoor", "iron_trapdoor"), ("copper_grate", "cut_copper"),
                     ("_copper_door", "iron_door")):
        if old in name:
            cand = name.replace(old, new)
            if "iron_" in new:
                cand = "minecraft:" + new
            if cand in known:
                return cand
    return None


def vanilla_blocks():
    with zipfile.ZipFile(CLIENT_JAR) as z:
        return {"minecraft:" + n[len("assets/minecraft/blockstates/"):-5]
                for n in z.namelist() if n.startswith("assets/minecraft/blockstates/") and n.endswith(".json")}


# --------------------------------------------------------------------------- readers
def parse_state(s):
    """'minecraft:oak_stairs[facing=east,half=top]' -> (name, {props})"""
    if "[" in s:
        name, rest = s.split("[", 1)
        props = dict(p.split("=", 1) for p in rest.rstrip("]").split(",") if "=" in p)
        return name, props
    return s, {}


def read_litematic(path):
    with gzip.open(path, "rb") as f:
        nbt = read_nbt(f.read())
    reg = max(nbt["Regions"].values(), key=lambda r: abs(r["Size"]["x"] * r["Size"]["y"] * r["Size"]["z"]))
    sx, sy, sz = (abs(reg["Size"][k]) for k in "xyz")
    palette = [(e["Name"], dict(e.get("Properties", {}))) for e in reg["BlockStatePalette"]]
    bits = max(2, (len(palette) - 1).bit_length())
    longs = np.array(reg["BlockStates"], dtype=np.int64).view(np.uint64)
    n = sx * sy * sz
    vals = np.empty(n, dtype=np.int16)                                 # palettes stay < 32768
    step = 1 << 22                                                     # unpack in slices: low memory
    for start in range(0, n, step):
        idx = np.arange(start, min(n, start + step), dtype=np.uint64) * np.uint64(bits)
        li = (idx >> np.uint64(6)).astype(np.int64)
        sb = idx & np.uint64(63)
        lo = longs[li] >> sb
        span = (sb + np.uint64(bits)) > np.uint64(64)
        nxt = np.minimum(li + 1, len(longs) - 1)
        hi = np.where(span, longs[nxt] << np.where(span, np.uint64(64) - sb, np.uint64(0)), np.uint64(0))
        vals[start:start + len(idx)] = ((lo | hi) & np.uint64((1 << bits) - 1)).astype(np.int16)
    return (sx, sy, sz), palette, vals.reshape(sy, sz, sx)          # litematic order: y, z, x


def read_schem(path):
    with gzip.open(path, "rb") as f:
        nbt = read_nbt(f.read())
    s = nbt.get("Schematic", nbt)
    if "Blocks" in s:                                                  # Sponge v3
        blocks = s["Blocks"]
        pal, data = blocks["Palette"], blocks["Data"]
    else:                                                              # Sponge v2
        pal, data = s["Palette"], s["BlockData"]
    sx, sy, sz = s["Width"], s["Height"], s["Length"]
    palette = [None] * (max(pal.values()) + 1)
    for state, i in pal.items():
        palette[i] = parse_state(state)
    out = np.empty(sx * sy * sz, dtype=np.int16)
    i = v = shift = 0
    k = 0
    for b in data:                                                     # varints
        b &= 0xFF
        v |= (b & 0x7F) << shift
        if b & 0x80:
            shift += 7
            continue
        out[k] = v
        k += 1
        v = shift = 0
    return (sx, sy, sz), palette, out.reshape(sy, sz, sx)


# --------------------------------------------------------------------------- NBT writer
def _w_str(o, s):
    b = s.encode("utf-8")
    o += struct.pack(">H", len(b)) + b


def _w_compound_body(o, d):
    for k, (t, v) in d.items():
        o.append(t)
        _w_str(o, k)
        _w_payload(o, t, v)
    o.append(0)


def _w_payload(o, t, v):
    if t == 3:
        o += struct.pack(">i", v)
    elif t == 8:
        _w_str(o, v)
    elif t == 9:
        et, items = v
        o.append(et if items else 0)
        o += struct.pack(">i", len(items))
        for it in items:
            _w_payload(o, et, it)
    elif t == 10:
        _w_compound_body(o, v)
    elif t == 11:
        o += struct.pack(">i", len(v)) + np.asarray(v, dtype=">i4").tobytes()
    else:
        raise ValueError(t)


def write_nbt(path, root):
    o = bytearray([10])
    _w_str(o, "")
    _w_compound_body(o, root)
    with gzip.open(path, "wb", compresslevel=6) as f:
        f.write(o)


# --------------------------------------------------------------------------- convert
LOOTABLE = {"minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel"}
# Containers whose surplus copies are deleted (a storage room keeps its shelves, barrels-as-logs...).
def _removable(name):
    return name in ("minecraft:chest", "minecraft:trapped_chest", "minecraft:ender_chest") or name.endswith("shulker_box")


def _palette_index(fixed, name, props):
    entry = (name, props)
    for i, e in enumerate(fixed):
        if e == entry:
            return i
    fixed.append(entry)
    return len(fixed) - 1


def new_floor_chests(grid, fixed, count):
    """A build with no chests at all gets `count` new ones: on a floor inside the build (air with a
    solid block below, air above and a roof somewhere overhead), spread out. Returns (y, z, x) rows."""
    is_air = np.array([n in AIR for n, _ in fixed], dtype=bool)
    solid = ~is_air[grid]
    sy = grid.shape[0]
    roofed = np.flip(np.logical_or.accumulate(np.flip(solid, axis=0), axis=0), axis=0)  # solid at or above
    ok = np.zeros_like(solid)
    ok[1:sy - 2] = (~solid[1:sy - 2]) & solid[0:sy - 3] & (~solid[2:sy - 1]) & roofed[3:sy]
    spots = np.argwhere(ok)
    if len(spots) == 0:
        return np.zeros((0, 3), dtype=np.int64)
    rng = np.random.default_rng(len(spots))
    spots = spots[rng.choice(len(spots), size=min(4000, len(spots)), replace=False)]
    pts = spots.astype(np.float64)
    picked = [int(np.argmin(pts[:, 0]))]                               # lowest floor first (main hall)
    dist = ((pts - pts[picked[0]]) ** 2).sum(axis=1)
    while len(picked) < min(count, len(spots)):
        nxt = int(np.argmax(dist))
        picked.append(nxt)
        dist = np.minimum(dist, ((pts - pts[nxt]) ** 2).sum(axis=1))
    chest = _palette_index(fixed, "minecraft:chest", {"facing": "north", "type": "single", "waterlogged": "false"})
    out = spots[picked]
    for (y, z, x) in out:
        grid[y, z, x] = chest
    return out


def thin_containers(grid, fixed, sx, sz, tables):
    """Schematics come without container contents, and big builds hold thousands of chests (Mega
    Castle: ~4000). Keep real loot chests spread over the build (4-50 by footprint, farthest-point
    sampling so they sit in different wings/floors; the highest quarter gets the rare table), delete
    the other chests/ender chests/shulker boxes and turn surplus barrels into stripped logs (same look,
    not openable). Returns [[x, y, z, loot_table], ...] in schematic coordinates."""
    names = [n for n, _ in fixed]
    lootable_ids = [i for i, n in enumerate(names) if n in LOOTABLE]
    container_ids = [i for i, n in enumerate(names) if n in LOOTABLE or _removable(n)]
    if not container_ids and not tables:
        return []
    cand = np.argwhere(np.isin(grid, lootable_ids))                    # rows of (y, z, x)
    # Big builds are meant to be explored: about one loot chest per 4000 m2 of footprint (4..50).
    want = max(4, min(50, (sx * sz) // 4000 + 4)) if tables else 0
    if tables and len(cand) < want:                                    # too few chests in the schematic
        extra = new_floor_chests(grid, fixed, want - len(cand))
        cand = np.concatenate([cand, extra]) if len(cand) else extra
    want = min(want, len(cand))
    chosen = []
    if want:
        pts = cand.astype(np.float64)
        centre = np.array([0, sz / 2, sx / 2])
        first = int(np.argmin(((pts[:, 1:] - centre[1:]) ** 2).sum(axis=1)))   # nearest the middle
        chosen = [first]
        dist = ((pts - pts[first]) ** 2).sum(axis=1)
        while len(chosen) < want:
            nxt = int(np.argmax(dist))
            chosen.append(nxt)
            dist = np.minimum(dist, ((pts - pts[nxt]) ** 2).sum(axis=1))
    keep = {tuple(cand[i]) for i in chosen}
    # Loot chests become single chests (their double-chest partner may be removed).
    for (y, z, x) in keep:
        name, props = fixed[grid[y, z, x]]
        if name != "minecraft:barrel" and props.get("type", "single") != "single":
            grid[y, z, x] = _palette_index(fixed, name, dict(props, type="single"))
    air = _palette_index(fixed, "minecraft:air", {})
    axis = {"up": "y", "down": "y", "north": "z", "south": "z", "east": "x", "west": "x"}
    for i in container_ids:
        name, props = fixed[i]
        mask = grid == i
        for (y, z, x) in keep:
            mask[y, z, x] = False
        if name == "minecraft:barrel":
            grid[mask] = _palette_index(fixed, "minecraft:stripped_spruce_log", {"axis": axis.get(props.get("facing"), "y")})
        else:
            grid[mask] = air
    ordered = sorted(keep, key=lambda p: -p[0])
    rare = max(1, len(ordered) // 4)
    return [[int(x), int(y), int(z), tables["rare"] if n < rare else tables["common"]]
            for n, (y, z, x) in enumerate(ordered)]


def find_access(solid, ground):
    """Where a staircase reaches a floating build (plan custom_landmarks "stair": true): an edge column of the main walking level, with a free 5x5 column
    3 blocks outside it for a spiral stair. Returns [stair_x, stair_z, top_y, edge_x, edge_z] in
    schematic coordinates, or None. The stair 5x5 stays inside one chunk (origin is chunk-aligned)."""
    sy, sz, sx = solid.shape
    occupied = solid.any(axis=0)                                       # (z, x)
    if not occupied.any():
        return None
    top = np.where(occupied, sy - 1 - np.argmax(solid[::-1], axis=0), -1)
    vals, counts = np.unique(top[occupied], return_counts=True)
    level = int(vals[np.argmax(counts)])                               # most common top: the island's ground, not towers
    best = None
    for z, x in np.argwhere(occupied):
        t = int(top[z, x])
        if abs(t - level) > 6:
            continue
        for dz, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            if 0 <= z + dz < sz and 0 <= x + dx < sx and occupied[z + dz, x + dx]:
                continue                                               # not an edge on this side
            cz, cx = z + 3 * dz, x + 3 * dx                            # stair centre, 3 blocks out
            if not (2 <= cz % 16 <= 13 and 2 <= cx % 16 <= 13):
                continue
            z0, z1, x0, x1 = cz - 2, cz + 3, cx - 2, cx + 3
            if z0 >= 0 and x0 >= 0 and z1 <= sz and x1 <= sx and occupied[z0:z1, x0:x1].any():
                continue                                               # lanterns/roots in the way
            if z0 < 0 or x0 < 0 or z1 > sz or x1 > sx:
                # outside the schematic box: free by definition, but keep the 5x5 in its chunk
                pass
            # and on the outside of the build: open from the stair to the schematic border
            ray = occupied[cz::dz, cx] if dx == 0 and dz > 0 else occupied[cz::-1, cx] if dx == 0 else                 occupied[cz, cx::dx] if dx > 0 else occupied[cz, cx::-1]
            if 0 <= cz < sz and 0 <= cx < sx and ray.any():
                continue
            score = abs(t - level)
            if best is None or score < best[0]:
                best = (score, [int(cx), int(cz), t, int(x), int(z)])
    return best[1] if best else None


def stand_cells(solid):
    """(y, z, x) cells a mob can stand in: solid below, 3 free blocks."""
    sy = solid.shape[0]
    ok = np.zeros_like(solid)
    ok[1:sy - 2] = solid[0:sy - 3] & ~solid[1:sy - 2] & ~solid[2:sy - 1] & ~solid[3:sy]
    return ok


def find_boss_spot(solid, ground):
    """The roomiest floor of the build for a boss fight: the stand cell with the most stand cells
    within 10 blocks on the same floor (+-1), a little biased to the middle. [x, y, z] or None."""
    ok = stand_cells(solid)
    sy, sz, sx = ok.shape
    best, best_score = None, -1.0
    r = 10
    for y in range(ground, sy - 3):
        layer = ok[y] | (ok[y - 1] if y > 0 else False) | (ok[y + 1] if y + 1 < sy else False)
        if layer.sum() < 120:
            continue
        cs = np.pad(layer.cumsum(0).cumsum(1), ((1, 0), (1, 0)))
        zz, xx = np.nonzero(ok[y])
        if len(zz) == 0:
            continue
        z0, z1 = np.clip(zz - r, 0, sz), np.clip(zz + r + 1, 0, sz)
        x0, x1 = np.clip(xx - r, 0, sx), np.clip(xx + r + 1, 0, sx)
        room = cs[z1, x1] - cs[z0, x1] - cs[z1, x0] + cs[z0, x0]
        centre = 1.0 - 0.25 * np.hypot((zz - sz / 2) / sz, (xx - sx / 2) / sx)
        score = room * centre
        i = int(np.argmax(score))
        if score[i] > best_score:
            best_score, best = score[i], [int(xx[i]), int(y), int(zz[i])]
    return best


def find_guard_spots(solid, count, avoid):
    """`count` roofed stand cells spread over the build (farthest-point sampling), not on `avoid`."""
    if count <= 0:
        return []
    ok = stand_cells(solid)
    roofed = np.flip(np.logical_or.accumulate(np.flip(solid, axis=0), axis=0), axis=0)
    sy = solid.shape[0]
    cover = np.zeros_like(ok)
    cover[:sy - 3] = roofed[3:]
    spots = np.argwhere(ok & cover)
    if len(spots) == 0:
        return []
    rng = np.random.default_rng(len(spots))
    spots = spots[rng.choice(len(spots), size=min(6000, len(spots)), replace=False)]
    pts = spots.astype(np.float64)
    first = int(np.argmin(pts[:, 0]))
    picked = [first]
    dist = ((pts - pts[first]) ** 2).sum(axis=1)
    if avoid:
        dist = np.minimum(dist, ((pts - np.array([avoid[1], avoid[2], avoid[0]])) ** 2).sum(axis=1))
    while len(picked) < min(count, len(spots)):
        nxt = int(np.argmax(dist))
        picked.append(nxt)
        dist = np.minimum(dist, ((pts - pts[nxt]) ** 2).sum(axis=1))
    return [[int(x), int(y), int(z)] for (y, z, x) in spots[picked]]


def convert(lid, src, known, tables=None, stair=False, boss=None, guards=False):
    (sx, sy, sz), palette, grid = (read_litematic if src.endswith(".litematic") else read_schem)(src)
    fixed, remapped = [], set()
    for name, props in palette:
        new = remap(name, known)
        if new is None:
            remapped.add(name)
            new, props = "minecraft:stone_bricks", {}
            print(f"    ! {name} -> stone_bricks")
        elif new != name:
            remapped.add(name)
        fixed.append((new, props))
    loot = thin_containers(grid, fixed, sx, sz, tables or {})
    is_air = np.array([n in AIR for n, _ in fixed], dtype=bool)
    solid = ~is_air[grid]

    # Foundation: bottom layers that cover most of the footprint.
    occupied = solid.any(axis=0)
    area = max(1, int(occupied.sum()))
    # A few sparse layers may hang under the base (Prismatic City: 23% at y0, then a full slab), so the
    # first solid run may start up to 8 layers up; it is buried so the build stands on the terrain.
    ground = 0
    started = False
    for y in range(min(sy, 32)):
        dense = solid[y].sum() >= 0.6 * area
        if dense:
            ground, started = y + 1, True
        elif started or y >= 8:
            break

    # Side boss arena spot and roofed guard spots (plan custom_landmarks "boss" / "guards").
    boss_spot = find_boss_spot(solid, ground) if boss else None
    guard_spots = find_guard_spots(solid, min(25, max(4, len(loot) // 2)) if guards else 0, boss_spot)
    out_dir = os.path.join(OUT, lid)
    if os.path.isdir(out_dir):
        shutil.rmtree(out_dir)
    os.makedirs(out_dir)
    tiles, total = [], 0
    for tx in range((sx + 15) // 16):
        for tz in range((sz + 15) // 16):
            sub = grid[:, tz * 16:(tz + 1) * 16, tx * 16:(tx + 1) * 16]
            ys, zs, xs = np.nonzero(~is_air[sub])
            if len(ys) == 0:
                continue
            states = sub[ys, zs, xs]
            used, inv = np.unique(states, return_inverse=True)
            pal = [{"Name": (8, fixed[u][0]), **({"Properties": (10, {k: (8, str(v)) for k, v in fixed[u][1].items()})}
                                               if fixed[u][1] else {})} for u in used]
            write_nbt(os.path.join(out_dir, f"{tx}_{tz}.nbt"), {
                "palette": (9, (10, pal)),
                "pos": (11, (ys.astype(np.int64) << 8 | zs << 4 | xs).astype(np.int32)),
                "state": (11, inv.astype(np.int32)),
            })
            tiles.append([tx, tz])
            total += len(ys)
    with open(os.path.join(out_dir, "index.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"size": [sx, sy, sz], "ground": ground, "tiles": tiles, "loot": loot,
                   "access": find_access(solid, ground) if stair else None,
                   "boss": (boss_spot + [boss]) if boss and boss_spot else None,
                   "guards": guard_spots,
                   "source": os.path.basename(src)}, f)
    mb = sum(os.path.getsize(os.path.join(out_dir, n)) for n in os.listdir(out_dir)) / 1e6
    print(f"  {lid:24s} {sx}x{sy}x{sz}  {total:>9,} khối  nền {ground}  {len(tiles)} ô  {mb:5.1f} MB  {len(loot)} rương loot"
          + (f"  (đổi {len(remapped)} loại khối mới)" if remapped else "")
          + (f"  boss@{boss_spot}" if boss else "") + (f"  {len(guard_spots)} lính canh" if guards else ""))
    return {"size": [sx, sy, sz], "ground": ground}


def main():
    plan = json.load(open(os.path.join(ROOT, "scripts", "structure_plan.json"), encoding="utf-8"))
    known = vanilla_blocks()
    only = set(sys.argv[1:])
    for lm in plan.get("custom_landmarks", []):
        if only and lm["id"] not in only:
            continue
        convert(lm["id"], os.path.join(ROOT, lm["file"]), known, plan.get("landmark_loot", {}).get(lm["region"]),
                lm.get("stair", False), lm.get("boss"), lm.get("guards", False))


if __name__ == "__main__":
    main()
