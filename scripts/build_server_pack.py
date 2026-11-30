"""Build a ready-to-host Forge server pack for multiplayer testing.

    .\\gradlew.bat build --no-daemon          (makes build/libs/eldenring_core-<version>.jar)
    python scripts/build_server_pack.py

Output: modpack/dist/EldenRingCore-<version>-server.zip containing
  - the Forge installer + install/start scripts (Windows .bat and Linux .sh)
  - mods/   every mod of modpack/mods.json that runs on a server (client-only ones are left out),
            checked against the pinned sha1, plus our own jar
  - config/ the modpack overrides (worldgen datapack via Open Loader, mod configs)
  - server.properties tuned for the pack, user_jvm_args.txt, HUONG_DAN.txt (Vietnamese guide)
The host still has to accept the Minecraft EULA themselves (eula.txt is not pre-filled).
"""
import glob
import hashlib
import json
import os
import shutil
import sys
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC = json.load(open(os.path.join(ROOT, "modpack", "mods.json"), encoding="utf-8"))
DIST = os.path.join(ROOT, "modpack", "dist")
DL_CACHE = os.path.join(DIST, ".download-cache")
GRADLE_CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1/maven.modrinth")
UA = {"User-Agent": "eldenring-core-server-pack/1.0"}

SERVER_PROPERTIES = """# Elden Ring Core - server.properties (sửa tùy ý)
motd=\\u00a76Elden Ring Core\\u00a7r - The Lands Between
difficulty=normal
# Epic Fight: né/lướt bị server coi là bay, phải bật để người chơi không bị kick
allow-flight=true
view-distance=10
simulation-distance=8
max-players=10
online-mode=true
spawn-protection=0
enable-command-block=true
level-type=minecraft\\:normal
"""

JVM_ARGS = """# RAM cho server: 6G là vừa cho 2-5 người. Máy yếu có thể để 5G, đông người thì 8G.
-Xms4G
-Xmx6G
"""


def sha1(path):
    h = hashlib.sha1()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(url, dest, expected_sha1=None):
    if os.path.exists(dest) and (expected_sha1 is None or sha1(dest) == expected_sha1):
        return dest
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    data = urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=300).read()
    if expected_sha1 and hashlib.sha1(data).hexdigest() != expected_sha1:
        raise SystemExit(f"sha1 sai: {url}")
    with open(dest, "wb") as f:
        f.write(data)
    return dest


def mod_jar(m):
    """Original (not deobfuscated) jar: from the Gradle cache when it matches, else downloaded."""
    for p in glob.glob(os.path.join(GRADLE_CACHE, m["project_id"], m["version_id"], "*", "*.jar")):
        if not p.endswith("-sources.jar") and sha1(p) == m["sha1"]:
            return p
    return fetch(m["url"], os.path.join(DL_CACHE, m["file"]), m["sha1"])


def main():
    version = SPEC["version"]
    forge = SPEC["forge"]
    mc = SPEC["minecraft"]
    jars = [p for p in glob.glob(os.path.join(ROOT, "build", "libs", "eldenring_core-*.jar"))
            if not any(k in os.path.basename(p) for k in ("sources", "javadoc", "slim"))]
    if not jars:
        raise SystemExit("Chưa có build/libs/eldenring_core-*.jar, chạy .\\gradlew.bat build trước.")
    our = max(jars, key=os.path.getmtime)

    out = os.path.join(DIST, f"EldenRingCore-{version}-server.zip")
    os.makedirs(DIST, exist_ok=True)
    installer_name = f"forge-{mc}-{forge}-installer.jar"
    installer = fetch(f"https://maven.minecraftforge.net/net/minecraftforge/forge/{mc}-{forge}/{installer_name}",
                      os.path.join(DL_CACHE, installer_name))

    included, skipped = [], []
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.write(installer, installer_name)
        for m in SPEC["mods"]:
            if m.get("server") == "unsupported":
                skipped.append(m["slug"])
                continue
            z.write(mod_jar(m), "mods/" + m["file"])
            included.append(m["slug"])
        z.write(our, "mods/" + os.path.basename(our))

        cfg_root = os.path.join(ROOT, "modpack", "overrides")
        for dirpath, _, files in os.walk(cfg_root):
            rel_dir = os.path.relpath(dirpath, cfg_root).replace(os.sep, "/")
            if rel_dir.startswith("config/openloader/resources"):
                continue  # client resource packs, not needed on a server
            if rel_dir.startswith("config/defaultoptions"):
                continue  # client keybind/options defaults
            for f in files:
                z.write(os.path.join(dirpath, f), (rel_dir + "/" + f).lstrip("./"))

        z.writestr("server.properties", SERVER_PROPERTIES)
        z.writestr("user_jvm_args.txt", JVM_ARGS)
        z.writestr("1-cai-dat-server.bat",
                   f"@echo off\r\njava -jar {installer_name} --installServer\r\n"
                   "echo.\r\necho Xong. Mo eula.txt, doi eula=false thanh eula=true roi chay 2-chay-server.bat\r\npause\r\n")
        z.writestr("2-chay-server.bat", "@echo off\r\ncall run.bat nogui\r\npause\r\n")
        z.writestr("1-cai-dat-server.sh", f"#!/bin/sh\njava -jar {installer_name} --installServer\n")
        z.writestr("2-chay-server.sh", "#!/bin/sh\n./run.sh nogui\n")
        z.writestr("HUONG_DAN.txt", GUIDE.format(version=version, mc=mc, forge=forge, n=len(included) + 1))

    print(f"Đã tạo {os.path.relpath(out, ROOT)} ({os.path.getsize(out) / 1e6:.0f} MB)")
    print(f"  mods server: {len(included)} + {os.path.basename(our)}")
    print(f"  bỏ (chỉ client): {', '.join(skipped)}")


GUIDE = """ELDEN RING CORE {version} - SERVER (Minecraft {mc}, Forge {forge}, {n} mod)

CẦN: Java 17 (https://adoptium.net/temurin/releases/?version=17), máy có >= 8 GB RAM.

CÀI LẦN ĐẦU
 1. Giải nén cả thư mục này ra một chỗ cố định (đường dẫn không dấu cho chắc).
 2. Chạy 1-cai-dat-server.bat (Linux: sh 1-cai-dat-server.sh). Chờ cài Forge xong.
 3. Chạy 2-chay-server.bat một lần -> server tạo eula.txt rồi tắt.
 4. Mở eula.txt, sửa eula=false thành eula=true (đồng ý điều khoản Minecraft), lưu.
 5. Chạy lại 2-chay-server.bat. Lần đầu tạo thế giới mất vài phút.

CHO NGƯỜI KHÁC VÀO
 - Cùng mạng LAN: vào bằng IP LAN của máy host (ipconfig -> IPv4), cổng 25565.
 - Qua Internet: mở cổng (port forward) TCP 25565 trên router, hoặc dùng dịch vụ tunnel
   như playit.gg nếu không mở được cổng.
 - Người chơi cài bản client: EldenRingCore-{version}.mrpack (Modrinth App / Prism Launcher ->
   Import). Phiên bản client và server phải giống nhau.

TRONG GAME
 - Đặt quyền OP cho mình ở cửa sổ server: op <tên>
 - Vào Lands Between: /eldenstory enter_world (mở sẵn 7 Site of Grace để dịch chuyển nhanh).
 - RAM server chỉnh trong user_jvm_args.txt (-Xmx6G).
 - server.properties để allow-flight=true vì né đòn của Epic Fight bị coi là bay.

LỖI THƯỜNG GẶP
 - "Unsupported class file major version": đang dùng Java khác 17.
 - Người chơi bị "mod mismatch": họ dùng bản client khác phiên bản server.
 - Server tự tắt khi tạo thế giới: thiếu RAM, tăng -Xmx trong user_jvm_args.txt.
"""

def build_client_zip():
    """Manual client install (CurseForge custom profile, any launcher without .mrpack support):
    mods/ + config/ + resourcepacks/ to drop into the profile folder."""
    version = SPEC["version"]
    jars = [p for p in glob.glob(os.path.join(ROOT, "build", "libs", "eldenring_core-*.jar"))
            if not any(k in os.path.basename(p) for k in ("sources", "javadoc", "slim"))]
    if not jars:
        raise SystemExit("Chưa có build/libs/eldenring_core-*.jar, chạy gradlew.bat build trước.")
    our = max(jars, key=os.path.getmtime)
    out = os.path.join(DIST, f"EldenRingCore-{version}-client-thucong.zip")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        n = 0
        for m in SPEC["mods"]:
            if m.get("client") == "unsupported":
                continue
            z.write(mod_jar(m), "mods/" + m["file"])
            n += 1
        z.write(our, "mods/" + os.path.basename(our))
        for rp in SPEC.get("resourcepacks", []):
            z.write(fetch(rp["url"], os.path.join(DL_CACHE, rp["file"]), rp["sha1"]), "resourcepacks/" + rp["file"])
        cfg_root = os.path.join(ROOT, "modpack", "overrides")
        for dirpath, _, files in os.walk(cfg_root):
            rel_dir = os.path.relpath(dirpath, cfg_root).replace(os.sep, "/")
            for f in files:
                z.write(os.path.join(dirpath, f), (rel_dir + "/" + f).lstrip("./"))
        z.writestr("HUONG_DAN_CLIENT.txt", CLIENT_GUIDE.format(version=version, mc=SPEC["minecraft"],
                                                                forge=SPEC["forge"], n=n + 1))
    print(f"Đã tạo {os.path.relpath(out, ROOT)} ({os.path.getsize(out) / 1e6:.0f} MB, {n + 1} mod)")


CLIENT_GUIDE = """ELDEN RING CORE {version} - CÀI CLIENT THỦ CÔNG (CurseForge / launcher khác)

CurseForge App:
 1. My Modpacks -> Create Custom Profile.
 2. Game Version: {mc}, Modloader: Forge {forge} (bấm mũi tên chọn đúng {forge}). Create.
 3. Bấm "..." ở profile -> Open Folder.
 4. Giải nén TOÀN BỘ file zip này vào thư mục đó (gộp với mods/ config/ resourcepacks/ sẵn có).
 5. Settings (bánh răng) -> Minecraft -> Java Settings -> Allocated Memory: 6144 MB trở lên.
 6. Play. Multiplayer -> Add Server -> địa chỉ server người host gửi.

Bản client và server phải cùng phiên bản {version} ({n} mod).
"""

if __name__ == "__main__":
    if "--client" in sys.argv:
        sys.exit(build_client_zip())
    sys.exit(main())
