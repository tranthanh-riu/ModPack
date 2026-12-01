"""Deep structure check for the Lands Between.

    python scripts/qa_structure_deep.py              # generate + analyse + render
    python scripts/qa_structure_deep.py --analyze    # re-analyse the last generated world only

1. Starts the dev server (same seed as run_full_qa_test.py), generates an 11x11 chunk area
   around every unique structure in scripts/structure_plan.json, saves and stops.
2. Reads the region files directly: structure starts (pieces + bounding boxes) and heightmaps.
3. Reports for each unique structure whether it was really built, its size, and where it sits
   against the surrounding ground (underground / on the surface / floating), water under it,
   overlaps with other unique structures.
4. Renders a top-down map of the area with the structure footprint drawn on it.

Output: run/qa_deep/report.json, run/qa_deep/img/*.png, run/qa_deep/index.html.
No third-party Python packages needed.
"""
import argparse
import gzip
import io
import json
import math
import os
import shutil
import struct
import subprocess
import sys
import threading
import time
import zlib
from collections import defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from run_full_qa_test import JAVA17, QA_SEED, RCON_PASS, RCON_PORT, ROOT, RUN_DIR, STRUCTURE_PLAN, SimpleRcon  # noqa: E402

# Fixed structures to check: the plan's uniques plus the schematic landmarks (eldenring_core:landmark/<id>).
TARGETS = STRUCTURE_PLAN["unique"] + [
    {"id": "eldenring_core:landmark/" + c["id"], "region": c["region"], "pos": c["pos"], "terrain": "surface",
     "kind": "landmark"} for c in STRUCTURE_PLAN.get("custom_landmarks", [])]

WORLD = "qa_deep_world"
DIM = "eldenring_core:lands_between"
RADIUS_CHUNKS = 5
OUT = os.path.join(RUN_DIR, "qa_deep")


# --------------------------------------------------------------------------- server
def generate():
    world = os.path.join(RUN_DIR, WORLD)
    shutil.rmtree(world, ignore_errors=True)
    shutil.rmtree(os.path.join(RUN_DIR, "config", "openloader", "data", "eldenring_worldgen"), ignore_errors=True)
    with open(os.path.join(RUN_DIR, "eula.txt"), "w") as f:
        f.write("eula=true\n")
    with open(os.path.join(RUN_DIR, "server.properties"), "w") as f:
        f.write(f"level-name={WORLD}\nlevel-seed={QA_SEED}\nonline-mode=false\nserver-port=25599\n"
                f"enable-rcon=true\nrcon.port={RCON_PORT}\nrcon.password={RCON_PASS}\nspawn-protection=0\n"
                "max-tick-time=-1\nview-distance=4\nsimulation-distance=4\n")
    env = os.environ.copy()
    if os.path.isdir(JAVA17):
        env["JAVA_HOME"] = JAVA17
        env["PATH"] = os.path.join(JAVA17, "bin") + os.pathsep + env.get("PATH", "")
    proc = subprocess.Popen([os.path.join(ROOT, "gradlew.bat"), "runServer", "--no-daemon", "-Pmodpack"], cwd=ROOT, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
    ready = threading.Event()

    def reader():
        for line in proc.stdout:
            if "RCON running on" in line or ("Done (" in line and "For help" in line):
                ready.set()

    threading.Thread(target=reader, daemon=True).start()
    t0 = time.time()
    while not ready.is_set():
        if proc.poll() is not None or time.time() - t0 > 300:
            raise SystemExit("Server did not start")
        time.sleep(0.5)
    time.sleep(2)
    rcon = SimpleRcon("127.0.0.1", RCON_PORT, RCON_PASS)
    rcon.sock.settimeout(120)
    print(f"Server ready in {time.time() - t0:.0f}s; generating {len(TARGETS)} areas")
    try:
        for i, u in enumerate(TARGETS, 1):
            x, z = u["pos"]
            dim = "minecraft:the_end" if u.get("region") == "the_end" else DIM
            r = RADIUS_CHUNKS * 16
            x0, z0, x1, z1 = x - r, z - r, x + r, z + r
            rcon.command(f"execute in {dim} run forceload add {x0} {z0} {x1} {z1}")
            t1 = time.time()
            probes = [(x, z), (x0, z0), (x1, z1), (x0, z1), (x1, z0)]
            while time.time() - t1 < 180:
                if all("passed" in (rcon.command(f"execute in {dim} if loaded {px} 0 {pz}") or "").lower() for px, pz in probes):
                    break
                time.sleep(0.5)
            rcon.command(f"execute in {dim} run forceload remove all")
            print(f"  [{i:2d}/{len(TARGETS)}] {u['id']} ({time.time() - t1:.1f}s)")
        rcon.command("save-all flush")
        time.sleep(3)
    finally:
        try:
            rcon.command("stop")
        except Exception:
            pass
        try:
            proc.wait(timeout=90)
        except subprocess.TimeoutExpired:
            proc.kill()


# --------------------------------------------------------------------------- NBT / anvil
def read_nbt(buf):
    pos = 0

    def u(fmt, n):
        nonlocal pos
        v = struct.unpack_from(fmt, buf, pos)
        pos += n
        return v[0]

    def string():
        n = u(">H", 2)
        nonlocal pos
        s = buf[pos:pos + n].decode("utf-8", "replace")
        pos += n
        return s

    def payload(t):
        nonlocal pos
        if t == 1: return u(">b", 1)
        if t == 2: return u(">h", 2)
        if t == 3: return u(">i", 4)
        if t == 4: return u(">q", 8)
        if t == 5: return u(">f", 4)
        if t == 6: return u(">d", 8)
        if t == 7:
            n = u(">i", 4); v = buf[pos:pos + n]; pos += n; return v
        if t == 8: return string()
        if t == 9:
            et = u(">b", 1); n = u(">i", 4)
            return [payload(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = u(">b", 1)
                if tt == 0:
                    return d
                k = string()
                d[k] = payload(tt)
        if t == 11:
            n = u(">i", 4); v = struct.unpack_from(f">{n}i", buf, pos); pos += 4 * n; return list(v)
        if t == 12:
            n = u(">i", 4); v = struct.unpack_from(f">{n}q", buf, pos); pos += 8 * n; return list(v)
        raise ValueError(f"bad tag {t}")

    t = u(">b", 1)
    string()
    return payload(t)


def iter_chunks(region_dir):
    for name in os.listdir(region_dir):
        if not name.endswith(".mca"):
            continue
        data = open(os.path.join(region_dir, name), "rb").read()
        if len(data) < 8192:
            continue
        for i in range(1024):
            off = int.from_bytes(data[i * 4:i * 4 + 3], "big") * 4096
            if not off:
                continue
            length = int.from_bytes(data[off:off + 4], "big")
            comp = data[off + 4]
            raw = data[off + 5:off + 4 + length]
            raw = zlib.decompress(raw) if comp == 2 else gzip.decompress(raw) if comp == 1 else raw
            yield read_nbt(raw)


def unpack(longs, bits, count):
    per = 64 // bits
    mask = (1 << bits) - 1
    out = []
    for v in longs:
        v &= 0xFFFFFFFFFFFFFFFF
        for j in range(per):
            out.append((v >> (j * bits)) & mask)
            if len(out) == count:
                return out
    return out


class World:
    def __init__(self, region_dir):
        self.top = {}        # (x, z) -> (y, block name) of the highest non-air block
        self.starts = defaultdict(list)
        for ch in iter_chunks(region_dir):
            if ch.get("Status", "").split(":")[-1] not in ("full", "heightmaps", "spawn", "light", "features"):
                continue
            cx, cz = ch["xPos"], ch["zPos"]
            for sid, st in ch.get("structures", {}).get("starts", {}).items():
                if st.get("id", "INVALID") != "INVALID" and st.get("Children"):
                    self.starts[sid].append(st)
            hm = ch.get("Heightmaps", {}).get("WORLD_SURFACE")
            secs = {s["Y"]: s for s in ch.get("sections", []) if "block_states" in s}
            if not hm or not secs:
                continue
            miny = min(secs) * 16
            heights = unpack(hm, 64 // -(-256 // len(hm)), 256)  # 9 bits at height 384, 10 at 512
            cache = {}
            for i, h in enumerate(heights):
                y = h + miny - 1
                lx, lz = i & 15, i >> 4
                name = self._block(secs, cache, lx, y, lz)
                self.top[(cx * 16 + lx, cz * 16 + lz)] = (y, name)

    @staticmethod
    def _block(secs, cache, lx, y, lz):
        sy = y >> 4
        s = secs.get(sy)
        if s is None:
            return "minecraft:air"
        bs = s["block_states"]
        pal = bs["palette"]
        if len(pal) == 1:
            return pal[0]["Name"]
        if sy not in cache:
            bits = max(4, (len(pal) - 1).bit_length())
            cache[sy] = unpack(bs["data"], bits, 4096)
        return pal[cache[sy][((y & 15) << 8) | (lz << 4) | lx]]["Name"]


# --------------------------------------------------------------------------- analysis
def bbox_of(start):
    bbs = [c["BB"] for c in start["Children"] if "BB" in c]
    return [min(b[0] for b in bbs), min(b[1] for b in bbs), min(b[2] for b in bbs),
            max(b[3] for b in bbs), max(b[4] for b in bbs), max(b[5] for b in bbs)], bbs


def ground_around(world, bb, gap=6, step=4):
    ys = []
    x0, z0, x1, z1 = bb[0] - gap, bb[2] - gap, bb[3] + gap, bb[5] + gap
    for x in range(x0, x1 + 1, step):
        for z in (z0, z1):
            t = world.top.get((x, z))
            if t: ys.append(t[0])
    for z in range(z0, z1 + 1, step):
        for x in (x0, x1):
            t = world.top.get((x, z))
            if t: ys.append(t[0])
    ys.sort()
    return ys[len(ys) // 2] if ys else None


def analyse(world):
    report = []
    boxes = {}
    for u in TARGETS:
        sid, (px, pz) = u["id"], u["pos"]
        found = [s for s in world.starts.get(sid, [])
                 if abs(s["ChunkX"] * 16 - px) <= RADIUS_CHUNKS * 16 and abs(s["ChunkZ"] * 16 - pz) <= RADIUS_CHUNKS * 16]
        row = {"id": sid, "region": u["region"], "kind": u.get("kind"), "boss": u.get("boss"), "plan": [px, pz]}
        if not found:
            row.update(status="missing", flags=["Không có công trình trong dữ liệu chunk"])
            report.append(row)
            continue
        bb, pieces = bbox_of(found[0])
        boxes[sid] = bb
        ground = ground_around(world, bb)
        size = [bb[3] - bb[0] + 1, bb[4] - bb[1] + 1, bb[5] - bb[2] + 1]
        cx, cz = (bb[0] + bb[3]) // 2, (bb[2] + bb[5]) // 2
        water = sum(1 for x in range(bb[0], bb[3] + 1, 2) for z in range(bb[2], bb[5] + 1, 2)
                    if "water" in world.top.get((x, z), (0, ""))[1])
        cells = max(1, ((bb[3] - bb[0]) // 2 + 1) * ((bb[5] - bb[2]) // 2 + 1))
        flags = []
        if len(found) > 1:
            flags.append(f"{len(found)} bản trong vùng quét")
        if ground is None:
            position = "không đo được mặt đất"
        elif bb[4] < ground - 2:
            position = f"dưới lòng đất (nóc thấp hơn mặt đất {ground - bb[4]} block)"
        elif bb[1] > ground + 6:
            position = f"lơ lửng (đáy cao hơn mặt đất {bb[1] - ground} block)"
        elif bb[1] < ground - 12:
            position = f"trên mặt đất, chân chìm {ground - bb[1]} block"
        else:
            position = "trên mặt đất"
        if water / cells > 0.25:
            flags.append(f"{100 * water // cells}% diện tích phía trên là nước")
        row.update(status="built", pieces=len(pieces), bbox=bb, size=size, ground=ground, position=position,
                   centre=[cx, cz], offset=round(math.hypot(cx - px, cz - pz)), flags=flags)
        report.append(row)
    # Any other structure (unique or minor, any mod) whose pieces intersect a unique structure's pieces.
    piece_boxes = {}
    for sid, starts in world.starts.items():
        for st in starts:
            for c in st["Children"]:
                if "BB" in c:
                    piece_boxes.setdefault(sid, []).append((st["ChunkX"], st["ChunkZ"], c["BB"]))

    def hit(a, b):
        return a[0] <= b[3] and b[0] <= a[3] and a[1] <= b[4] and b[1] <= a[4] and a[2] <= b[5] and b[2] <= a[5]

    for row in report:
        if row["status"] != "built":
            continue
        own = piece_boxes.get(row["id"], [])
        mine = [bb for cx, cz, bb in own]
        clashes = set()
        for sid, lst in piece_boxes.items():
            for cx, cz, bb in lst:
                if sid == row["id"] and any(bb is m for m in mine):
                    continue
                if any(hit(bb, m) for m in mine):
                    clashes.add(sid)
        clashes.discard(row["id"])
        for sid in sorted(clashes):
            row["flags"].append("đè lên / bị đè bởi " + sid)
        row["clashes"] = sorted(clashes)
    return report


# --------------------------------------------------------------------------- render
COLOURS = [
    ("water", (52, 92, 196)), ("lava", (230, 110, 20)), ("magma", (180, 70, 20)), ("ice", (160, 200, 240)),
    ("snow", (240, 244, 248)), ("powder_snow", (240, 244, 248)), ("grass_block", (96, 150, 60)),
    ("moss", (90, 130, 50)), ("leaves", (50, 105, 40)), ("azalea", (70, 120, 50)), ("cherry_leaves", (232, 170, 200)),
    ("mycelium", (120, 100, 120)), ("podzol", (110, 80, 40)), ("short_grass", (100, 160, 60)), ("tall_grass", (100, 160, 60)),
    ("fern", (80, 140, 60)), ("flower", (180, 160, 80)), ("tulip", (200, 120, 120)), ("bush", (80, 130, 60)),
    ("red_sand", (180, 90, 40)), ("sandstone", (210, 196, 150)), ("sand", (220, 206, 160)), ("terracotta", (160, 85, 60)),
    ("gravel", (130, 124, 118)), ("mud", (70, 60, 55)), ("dirt", (120, 86, 58)), ("clay", (150, 155, 170)),
    ("log", (100, 75, 45)), ("wood", (100, 75, 45)), ("planks", (170, 135, 85)), ("stairs", (150, 140, 130)),
    ("slab", (150, 140, 130)), ("blackstone", (45, 40, 48)), ("basalt", (70, 70, 75)), ("obsidian", (30, 20, 45)),
    ("deepslate", (75, 75, 80)), ("netherrack", (110, 40, 40)), ("nether_brick", (60, 25, 30)), ("calcite", (225, 225, 220)),
    ("quartz", (235, 230, 225)), ("amethyst", (150, 100, 200)), ("glass", (190, 225, 235)), ("wool", (220, 220, 220)),
    ("brick", (150, 85, 70)), ("cobble", (125, 125, 125)), ("andesite", (135, 135, 135)), ("granite", (150, 105, 90)),
    ("diorite", (200, 200, 200)), ("tuff", (110, 112, 105)), ("stone", (125, 125, 125)), ("ore", (125, 125, 125)),
]


def colour(name):
    n = name.split(":")[-1]
    for key, c in COLOURS:
        if key in n:
            return c
    h = zlib.crc32(n.encode())
    return (90 + h % 120, 90 + (h >> 8) % 120, 90 + (h >> 16) % 120)


def write_png(path, w, h, rows):
    raw = b"".join(b"\x00" + bytes(r) for r in rows)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b""))


def render(world, row, path, half=80, scale=3):
    cx, cz = row.get("centre") or row["plan"]
    x0, z0 = cx - half, cz - half
    n = half * 2
    px = [[(16, 16, 20)] * (n * scale) for _ in range(n * scale)]
    pix = [[None] * n for _ in range(n)]
    for j in range(n):
        for i in range(n):
            t = world.top.get((x0 + i, z0 + j))
            if not t:
                pix[j][i] = (16, 16, 20)
                continue
            r, g, b = colour(t[1])
            w = world.top.get((x0 + i - 1, z0 + j - 1))
            shade = 1.0 if not w else max(0.7, min(1.3, 1.0 + (t[0] - w[0]) * 0.06))
            pix[j][i] = (min(255, int(r * shade)), min(255, int(g * shade)), min(255, int(b * shade)))

    def mark(i, j, c):
        if 0 <= i < n and 0 <= j < n:
            pix[j][i] = c

    for bb in ([row["bbox"]] if row.get("bbox") else []):
        for i in range(bb[0], bb[3] + 1):
            mark(i - x0, bb[2] - z0, (230, 40, 40)); mark(i - x0, bb[5] - z0, (230, 40, 40))
        for j in range(bb[2], bb[5] + 1):
            mark(bb[0] - x0, j - z0, (230, 40, 40)); mark(bb[3] - x0, j - z0, (230, 40, 40))
    px0, pz0 = row["plan"]
    for d in range(-4, 5):
        mark(px0 - x0 + d, pz0 - z0, (255, 220, 0)); mark(px0 - x0, pz0 - z0 + d, (255, 220, 0))
    rows = []
    for j in range(n):
        line = []
        for i in range(n):
            line.extend(pix[j][i] * scale)
        flat = [v for v in line]
        for _ in range(scale):
            rows.append(flat)
    write_png(path, n * scale, n * scale, rows)


# --------------------------------------------------------------------------- main
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--analyze", action="store_true", help="skip generation, analyse the existing world")
    ap.add_argument("--only", help="comma-separated id fragments: check only matching structures (quick re-test)")
    args = ap.parse_args()
    if args.only:
        keep = [t for t in TARGETS if any(f in t["id"] for f in args.only.split(","))]
        TARGETS[:] = keep
    sys.stdout.reconfigure(line_buffering=True)
    if not args.analyze:
        generate()
    region_dir = os.path.join(RUN_DIR, WORLD, "dimensions", "eldenring_core", "lands_between", "region")
    t0 = time.time()
    world = World(region_dir)
    print(f"Read {len(world.top)} columns, {sum(len(v) for v in world.starts.values())} structure starts in {time.time() - t0:.0f}s")
    report = analyse(world)
    os.makedirs(os.path.join(OUT, "img"), exist_ok=True)
    for row in report:
        row["image"] = "img/" + row["id"].replace(":", "__").replace("/", "_") + ".png"
        render(world, row, os.path.join(OUT, row["image"]))
    json.dump(report, open(os.path.join(OUT, "report.json"), "w", encoding="utf-8"), indent=1, ensure_ascii=False)
    built = sum(r["status"] == "built" for r in report)
    print(f"\nBuilt {built}/{len(report)}")
    for r in report:
        if r["status"] != "built" or r["flags"]:
            print(f"  {r['region']:9s} {r['id']:44s} {r.get('position', r['status'])}  {'; '.join(r['flags'])}")
    for r in report:
        if r["status"] == "built":
            print(f"  {r['region']:9s} {r['id']:44s} {r['size'][0]}x{r['size'][2]} h{r['size'][1]}  {r['position']}")
    return 0 if built == len(report) else 1


if __name__ == "__main__":
    sys.exit(main())
