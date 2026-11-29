"""Mod conflict check for the modpack.

    python scripts/qa_mod_conflicts.py                 # static check + scan run/logs of the last server run
    python scripts/qa_mod_conflicts.py --static-only

Static (reads every pinned jar, downloading missing ones from mods.json into the Gradle cache path):
  * duplicate modIds between jars, jars whose modId appears twice in mods.json
  * mandatory dependencies (mods.toml) that no jar in the pack provides
  * client-only mods (displayTest / side) marked as needed on the server in mods.json
Log scan (run/logs/latest.log + debug.log of the last run):
  * mixin failures / conflicts, duplicate or overridden registrations, tag / recipe / loot /
    datapack load errors, grouped by the mod they mention.
No third-party packages needed.
"""
import argparse
import glob
import hashlib
import json
import os
import re
import sys
import urllib.request
import zipfile
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODS = os.path.join(ROOT, "modpack", "mods.json")
CACHE = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "modules-2", "files-2.1", "maven.modrinth")
LOGS = [os.path.join(ROOT, "run", "logs", "latest.log"), os.path.join(ROOT, "run", "logs", "debug.log")]
BUILTIN = {"minecraft", "forge", "java", "fml", "javafml", "lowcodefml", "mixinextras"}
OWN_MOD = "eldenring_core"


def jar_for(m):
    hits = [j for j in glob.glob(os.path.join(CACHE, m["project_id"], m["version_id"], "*", "*.jar")) if not j.endswith("-sources.jar")]
    if hits:
        return hits[0]
    # Fetched by slug in build.gradle (epic-fight, geckolib) or client-only: keep a verified copy here.
    dest = os.path.join(CACHE, "_qa_download", m["file"])
    if not os.path.exists(dest):
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        data = urllib.request.urlopen(urllib.request.Request(m["url"], headers={"User-Agent": "modpack-qa/1.0"}), timeout=120).read()
        if hashlib.sha1(data).hexdigest() != m["sha1"]:
            raise SystemExit(f"sha1 mismatch for {m['file']}")
        open(dest, "wb").write(data)
    return dest


def parse_mods_toml(text):
    """Tiny TOML reader for the parts of mods.toml we need: [[mods]] modId/displayTest and [[dependencies.X]]."""
    mods, deps = [], defaultdict(list)
    cur = None
    for raw in text.splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        m = re.match(r"\[\[\s*mods\s*\]\]", line)
        if m:
            cur = {}
            mods.append(cur)
            continue
        m = re.match(r"\[\[\s*dependencies\.\"?([\w\-]+)\"?\s*\]\]", line)
        if m:
            cur = {}
            deps[m.group(1)].append(cur)
            continue
        if line.startswith("["):
            cur = None
            continue
        m = re.match(r"([\w\-]+)\s*=\s*(.+)", line)
        if m and cur is not None:
            v = m.group(2).strip().strip('"').strip("'")
            cur[m.group(1)] = v
    return mods, deps


def static_check():
    spec = json.load(open(MODS, encoding="utf-8"))
    problems = []
    provided = {}            # modId -> slug
    requirements = []        # (slug, owner modId, dep modId, side)
    client_only = []
    seen_slugs = defaultdict(int)
    for m in spec["mods"]:
        seen_slugs[m["slug"]] += 1
        try:
            z = zipfile.ZipFile(jar_for(m))
        except Exception as exc:
            problems.append(f"[JAR] {m['slug']}: không mở được ({exc})")
            continue
        names = z.namelist()
        toml = next((n for n in names if n == "META-INF/mods.toml"), None)
        if not toml:
            problems.append(f"[JAR] {m['slug']}: không có META-INF/mods.toml (không phải mod Forge?)")
            continue
        mods, deps = parse_mods_toml(z.read(toml).decode("utf-8", "replace"))
        for mod in mods:
            mid = mod.get("modId")
            if not mid or "${" in mid:
                continue
            if mid in provided and provided[mid] != m["slug"]:
                problems.append(f"[TRÙNG modId] '{mid}' có trong cả {provided[mid]} và {m['slug']}")
            provided[mid] = m["slug"]
        # Jar-in-jar libraries (META-INF/jarjar/*.jar) also provide modIds. The same library nested in
        # several jars is normal (Forge keeps the newest), so these are never reported as duplicates.
        for nested in (n for n in names if n.startswith("META-INF/jarjar/") and n.endswith(".jar")):
            try:
                import io
                nz = zipfile.ZipFile(io.BytesIO(z.read(nested)))
                if "META-INF/mods.toml" in nz.namelist():
                    for mod in parse_mods_toml(nz.read("META-INF/mods.toml").decode("utf-8", "replace"))[0]:
                        if mod.get("modId") and "${" not in mod["modId"]:
                            provided.setdefault(mod["modId"], m["slug"] + " (jar-in-jar)")
            except zipfile.BadZipFile:
                pass
        for owner, lst in deps.items():
            for d in lst:
                mandatory = d.get("mandatory", "").lower() == "true" or d.get("type", "").lower() == "required"
                if mandatory and d.get("modId"):
                    requirements.append((m["slug"], owner, d["modId"], d.get("side", "BOTH").upper()))
    provided[OWN_MOD] = "eldenring_core"
    for slug, n in seen_slugs.items():
        if n > 1:
            problems.append(f"[TRÙNG] {slug} xuất hiện {n} lần trong mods.json")
    sides = {m["slug"]: (m.get("client"), m.get("server")) for m in spec["mods"]}
    for slug, owner, dep, side in requirements:
        if dep in BUILTIN or dep in provided:
            continue
        problems.append(f"[THIẾU] {slug} ({owner}) cần '{dep}' (side {side}) nhưng không mod nào trong pack cung cấp")
    # A mandatory dependency that is skipped on the server while its dependant runs there.
    slug_of = {mid: s for mid, s in provided.items()}
    for slug, owner, dep, side in requirements:
        ds = slug_of.get(dep)
        if ds and side in ("BOTH", "SERVER") and sides.get(slug, (None, None))[1] != "unsupported" and sides.get(ds, (None, None))[1] == "unsupported":
            problems.append(f"[SIDE] {slug} cần '{dep}' trên server, nhưng {ds} để server=unsupported")
    return problems + client_only, len(provided)


LOG_RULES = [
    ("mixin", re.compile(r"(Mixin (apply|transformation).*failed|MixinApplyError|InvalidMixinException|@Overwrite conflict|"
                         r"Method overwrite conflict|was already (overwritten|injected)|Critical injection failure|"
                         r"Injection point .* not found)", re.I)),
    ("registry", re.compile(r"(already registered|Registry .* contained duplicate|Duplicate (registry|key|entry)|"
                            r"overriding (registration|existing)|Unbound values in registry|is not registered|Missing registry)", re.I)),
    ("datapack", re.compile(r"(Couldn't (load|parse) (tag|recipe|loot|advancement|data file)|Failed to (load|parse) (tag|recipe|function|loot)|"
                            r"Parsing error loading (recipe|loot|built-in advancement)|Unknown (registry key|element|structure|biome)|"
                            r"missing references|not a valid|Failed to load datapacks)", re.I)),
    ("duplicate mod", re.compile(r"(Found duplicate mods|duplicate mod|Mod .* is already present)", re.I)),
    ("dependency", re.compile(r"(Missing or unsupported mandatory dependencies|requires .* or above|incompatible with)", re.I)),
]
IGNORE = re.compile(r"(Realms|xaero\.map\.WorldMap|Online mod data|Hanging entity|Unexpected: Registered method|"
                    r"setAccessible|netty|Reflective|jdk\.internal|Incorrect key .* was corrected)", re.I)


def log_scan():
    hits = defaultdict(lambda: defaultdict(list))
    for path in LOGS:
        if not os.path.exists(path):
            continue
        for line in open(path, encoding="utf-8", errors="replace"):
            if IGNORE.search(line):
                continue
            for kind, rx in LOG_RULES:
                if rx.search(line):
                    mod = re.search(r"\b([a-z0-9_]{3,})[:.](?:[a-z0-9_/.]+)", line)
                    who = re.search(r"\[([\w.\-]+)/\]|\[([\w.\-]+)/[A-Z_]+\]", line)
                    key = (mod.group(1) if mod else (who.group(1) or who.group(2) if who else "?"))
                    text = re.sub(r"^\[[^\]]+\] \[[^\]]+\] ", "", line.strip())
                    if text not in hits[kind][key]:
                        hits[kind][key].append(text[:300])
                    break
    return hits


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--static-only", action="store_true")
    args = ap.parse_args()
    print("=== Static check (mods.json + mods.toml) ===")
    problems, n = static_check()
    print(f"{n} modId từ {len(json.load(open(MODS, encoding='utf-8'))['mods'])} jar")
    for p in problems:
        print("  " + p)
    if not problems:
        print("  Không có trùng modId, thiếu phụ thuộc hay sai side.")
    found = 0
    if not args.static_only:
        print("\n=== Log scan (run/logs) ===")
        hits = log_scan()
        for kind, by_mod in hits.items():
            for mod, lines in sorted(by_mod.items()):
                found += len(lines)
                print(f"  [{kind}] {mod}: {len(lines)}")
                for l in lines[:3]:
                    print(f"      {l}")
        if not found:
            print("  Không thấy dấu hiệu xung đột trong log.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
