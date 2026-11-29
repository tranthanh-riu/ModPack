# Nguồn Công Trình Đề Xuất Cho 7 Vùng Lands Between

Tài liệu này điền nguồn tải cụ thể cho checklist ở [09_STRUCTURE_SELECTION_GUIDE.md](09_STRUCTURE_SELECTION_GUIDE.md). Với mỗi công trình cần có, tài liệu ghi mod hoặc schematic phù hợp, ID của structure, và cách gắn nó vào biome Terralith của vùng đó.

- Tham khảo thêm modpack **Shattered Ring 2.0** (AsianHalfSquat, Forge 1.20.1): [CurseForge](https://www.curseforge.com/minecraft/modpacks/shattered-ring), video [1](https://www.youtube.com/watch?v=-2PQ5hDejUM) và [2](https://www.youtube.com/watch?v=IL804sqMbbE).
- Mọi ID structure ghi dưới đây đều lấy từ chính file jar Forge 1.20.1 tải trên Modrinth, trong thư mục `data/*/worldgen/structure/`. Riêng những chỗ ghi *(chưa xác minh)* thì chưa kiểm tra được.
- Planet Minecraft, Abfielder và minecraft-schematics chặn công cụ tự động, nên các link từ những trang này cần mở tay để kiểm tra.

**Ký hiệu trạng thái**

| Ký hiệu | Ý nghĩa |
|---|---|
| ✅ | Mod đã có trong `modpack/mods.json` từ trước |
| 🆕 | Mod vừa thêm từ danh sách Shattered Ring, đã chạy QA, đạt 3/3 stage |
| ➕ | Mod đề xuất thêm, chưa có trong `mods.json` |
| 📐 | Schematic, phải chuyển sang `.nbt` mới tự sinh được |
| 🛠 | Chưa tìm thấy nguồn tải, phải tự xây |

---

## 0. Cách gắn công trình vào biome

Mọi file override đặt trong datapack `modpack/overrides/config/openloader/data/eldenring_worldgen/data/<namespace>/...`.

1. **Mod dùng biome tag** (đa số mod): ghi đè file `tags/worldgen/biome/has_structure/<tên>.json` với `"replace": true` và chỉ liệt kê biome Terralith của vùng cần sinh. Hiện các file tag của repo đang để `"replace": false`, tức là vẫn giữ danh sách biome gốc của mod. Trong Lands Between chỉ có biome Terralith nên chưa thành vấn đề, nhưng dùng `true` sẽ chắc chắn hơn.
2. **Có 3 kiểu ngoại lệ:**
   - Tag nằm ở đường dẫn khác: Grim Kingdoms và ATi Structures dùng `tags/worldgen/biome/<tên>.json`, không có thư mục `has_structure/`.
   - Danh sách biome ghi cứng trong file structure: phải chép file `worldgen/structure/<tên>.json` vào datapack rồi sửa trường `biomes`. Các mod bị trường hợp này là Castle Shift, Gothic Church, Forgotten Church, Villager Windmill, Frozen Zombie Castle, Giant Cherry Bonsai, `structory:swamp_ruin`, `nova_structures:firewatch_tower_forest` và `nova_structures:nether_skeleton_tower_basalt`.
   - Một tag dùng chung cho rất nhiều structure: `#mvs:is_overworld` của Moog's, các tag `collections/*` của Dungeons and Taverns, và các tag của Structory Towers. Sửa tag sẽ kéo theo hàng chục công trình khác, nên phải sửa trường `biomes` trong từng file structure.
3. **Structure vốn sinh ở Nether** dùng độ cao tuyệt đối: `explorify:black_spiral`, `dungeons_enhanced:black_citadel`, `cataclysm:soul_black_smith` và `cataclysm:burning_arena`. Nếu chỉ sửa tag, chúng sẽ bị chôn trong núi. Phải sửa thêm `start_height` hoặc `project_start_to_heightmap` trong file structure, rồi chạy thử.
4. **Mod không có structure để gắn tag:** YUNG's Bridges và YUNG's Extras đặt công trình dưới dạng feature, không có structure ID. YUNG's Bridges chỉ sinh cầu ở biome `#minecraft:is_river`.
5. **Schematic:** 4 file `.schem` đang nằm trong `config/worldedit/schematics/` (Erdtree, Haligtree, Leyndell, Volcano Manor) hiện không tự sinh trong thế giới, và modpack cũng không có WorldEdit. Muốn chúng tự sinh thì phải chuyển sang `.nbt`. Một khối structure block tối đa 48×48×48, nên công trình lớn hơn phải cắt thành nhiều mảnh jigsaw, hoặc viết code đặt file NBT lớn một lần. Schematic lưu ở bản mới hơn 1.20.1 thì phải hạ phiên bản trước, bằng Amulet hoặc Litematica bản mới.

---

## 1. Limgrave — `highlands`, `forested_highlands`, `blooming_plateau`, `white_cliffs` · hang `cave/crystal_caves`

| Hạng mục | Đề xuất (theo thứ tự ưu tiên) | Trạng thái |
|---|---|---|
| **Thành trên vách đá, có cầu đá và sân trong** | 1. Schematic Stormveil (Kalret) đã có ở `reference/elden_maps/01_stormveil_kalret.zip` · 2. `valhelsia_structures:castle` / `castle_ruin` · 3. `castle_dungeons` (lâu đài sinh bằng code, có illager) · 4. `castleshift:castle` (lâu đài 4 tầng sinh ngẫu nhiên, LGPL-3.0, biome ghi cứng) | 📐 · 🆕 · 🆕 · ➕ |
| **Nhà thờ đá đổ nát** | 1. `structory:abandoned_chapel` (đã đạt QA ở Limgrave) · 2. Schematic "Medieval Ruined Church" của krxskins, `.schem`, 59×37, cao 49, lưu ở 1.20.4: https://www.mc-mod.net/?p=538531 | ✅ · 📐 |
| Chòi canh ven đường | `explorify:watchtower/plains` · `valhelsia_structures:tower_ruin` · Grim Kingdoms Vanilla Edition (`grim_kingdoms:river_bend_watch`, `old_timber_watch`, `tor_tower`) · `structory:firetower` | ✅ · 🆕 · ➕ · ✅ |
| Doanh trại lính | `dungeons_arise:illager_campsite` · `dungeons_enhanced:pillager_camp` · `eugene:camp` (mod Camps. Castles. Carriages.) | ✅ · 🆕 · ➕ |
| Tường đổ nát có cầu thang xuống hầm | `dungeons_enhanced:ruined_building` · `nova_structures:wild_ruin` / `underground_house` (Dungeons and Taverns) · `philipsruins:level_one_ruins` / `level_two_ruins` · `structory:ruin_grassy` | 🆕 · ➕ · ➕ · ✅ |
| Cửa hầm mỏ trong vách núi | `dungeons_arise:mining_system` · `terralith:underground/mining_outpost` · `mvs:mine_with_campsite` (Moog's) | ✅ · ✅ · ➕ |
| Đấu trường tròn | `dungeons_arise:coliseum` (thêm `highlands` và `blooming_plateau` vào `coliseum_biomes`) · `grim_kingdoms:weathered_colosseum` | ✅ · ➕ |

## 2. Liurnia — `moonlight_valley`, `orchid_swamp`, `moonlight_grove` · hang `cave/crystal_caves`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Học viện Gothic xanh lam giữa hồ, có cầu vòm** | 1. Schematic Raya Lucaria (Ryuunin) đã có ở `reference/elden_maps/02_raya_lucaria_ryuunin.zip` · 2. `mvs:cathedral` *(chưa xem hình)* | 📐 · ➕ |
| **Dinh thự quý tộc có tường thấp bao quanh** | 1. `structory:old_manor` · 2. `nova_structures:illager_manor` · 3. Schematic "Medieval Manor House" của Cuchufly_, `.litematic`, 53×47, cao 105, lưu ở 1.21.8: https://www.mc-mod.net/schematics/medieval-manor-house/ | ✅ · ➕ · 📐 |
| Tháp pháp sư cao, mảnh | `terralith:mage_tower` và `terralith:mage_complex`: **đã có sẵn trong Terralith**, tag đã gồm `moonlight_valley` và `moonlight_grove` · `dungeons_enhanced:witch_tower` | ✅ · 🆕 |
| Cột đá ngập nửa dưới hồ | Chưa có công trình nào khớp hẳn. Gần nhất: `dungeons_enhanced:sunken_shrine` · `structory:swamp_ruin` (sửa file structure sang `orchid_swamp`) · `mvs:stone_pillars` · `philipsruins:ocean_ruins` (đổi tag sang biome hồ) | 🆕 · ✅ · ➕ · ➕ · 🛠 nên tự xây NBT nhỏ |
| Thành phố đá trắng dưới lòng đất | 1. Schematic Nokstella (Lobsterrr) đã có ở `reference/elden_maps/02_nokstella_lobsterrr.zip` · 2. `underground_villages:underground_village` (MIT) · 3. `philipsruins:lost_soul_city` | 📐 · ➕ · ➕ |
| Cầu nối các kênh hồ | YUNG's Bridges, chỉ sinh nếu có biome sông | 🆕 |

## 3. Caelid — `scarlet_mountains`, `ashen_savanna`, `red_oasis` · hang `cave/fungal_caves`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Pháo đài đá đỏ sát vách đá** | 1. Schematic "Desert Fortress" (sa thạch, có viền terracotta đỏ; đổi vật liệu sang red sandstone và granite), có cả `.litematic`/`.schem`: https://mcbuild.org/schematics/18710:desert-fortress · 2. `philipsruins:badlands_structures` (kiểm tra kỹ tag, xem ghi chú) · 3. `structory_towers:nomad_outpost` | 📐 · ➕ · ✅ |
| **Chiến trường cắm kiếm và cờ** | Không có mod nào làm đúng kiểu này. Tạm dùng `dungeons_arise:coliseum` (đá, sa thạch đỏ, lửa) hoặc `grim_kingdoms:weathered_colosseum`. Bản chuẩn thì tự xây NBT bằng banner, armor stand và item frame | ✅ · ➕ · 🛠 |
| **Đại điện đen–đỏ dưới lòng đất, có tế đàn** | 1. `dungeons_enhanced:deep_crypt` (deepslate nứt, banner đỏ, nến; sinh ở Y thấp, mặc định toàn overworld) · 2. `dungeons_arise:scorched_mines` (blackstone, gạch nether đỏ, dung nham) | 🆕 · ✅ |
| Thị trấn ma | `graveyard:overrun_savanna_village` / `overrun_desert_village`, dùng thay Hostile Villages · `nova_structures:ruin_town` | ✅ · ➕ |
| Pháo đài nhỏ cháy xém | `valhelsia_structures:castle_ruin` / `tower_ruin` · `ati_structures:haunted_ruin` · schematic "castle ruins" của Claymore242: https://mcbuild.org/schematics/4830:castle-ruins | 🆕 · ➕ · 📐 |
| Đền bị rễ và nấm mục bám kín | `ati_structures:rotting_temple` / `rotting_temple_underground` · `structory_towers:ancient_temple` · `explorify:ruins` | ➕ · ✅ · ✅ |
| Nghĩa địa | `graveyard:small_desert_graveyard`, `small_savanna_grave`, `crypt` · `nova_structures:undead_crypt` | ✅ · ➕ |
| Cửa hầm mỏ đất đỏ | `nova_structures:badlands_miner_outpost` · `repurposed_structures:mineshaft_desert` / `mineshaft_savanna` · `betterdeserttemples` (đền chôn dưới cát) | ➕ · ➕ · 🆕 |

> Sương tím/đỏ của Caelid phải chỉnh ở phần fog của biome, không làm được bằng structure.

## 4. Altus Plateau & Leyndell — `yellowstone`, `birch_taiga`, `haze_mountain` · hang `cave/underground_jungle`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Cây vàng khổng lồ phát sáng** | 1. `erdtree_golden.schem` (Abfielder) đã có · 2. "Elden Ring Yggdrasil Tree" của LeonisBuilds, `.schem`, 280×273×267, lưu ở 1.20.4: https://www.mc-mod.net/schematics/elden-ring-yggdrasil-tree/ · 3. "Golden Decorative Tree" của emgvacation, tán phát sáng nhờ froglight, 99×134×138, lưu ở 1.21.9: https://www.mc-mod.net/?p=529843 | 📐 · 📐 · 📐 |
| **Thánh đường hoặc cung điện đá sáng màu, có quảng trường bậc thang** | 1. `leyndell_cathedral.schem` (Cologne Cathedral) đã có · 2. `mvs:cathedral`. Phần quảng trường bậc thang chưa có nguồn nào | 📐 · ➕ · 🛠 |
| Cối xay gió | `dungeons_arise:illager_windmill` (thêm `yellowstone` và `birch_taiga` vào tag) · `mvs:windmill` · `villager_windmill:windmill` | ✅ · ➕ · ➕ |
| Lâu đài trong đầm lầy rìa cao nguyên | 1. `dungeons_arise:keep_kayra`: khớp nhất, mặc định đã sinh ở đầm lầy · 2. `valhelsia_structures:castle_ruin` · 3. `eugene:castle` | ✅ · 🆕 · ➕ |
| Tháp canh đá sáng và cổng thành | `nova_structures:firewatch_tower_birch`: tag sẵn đã có `terralith:birch_taiga`, không cần sửa · `mvs:diorite_tower`, `mvs:sunzi_gate` · `explorify:watchtower/plains` | ➕ · ➕ · ✅ |
| Cống ngầm mê cung | `dungeoncrawl:dungeon` (tag `dungeoncrawl:has_structure/dungeon`) · Epic Dungeons `overhauledstructures:overhauleddungeonspiders`, có thể là "Forgotten Sewers" *(chưa xác minh)* · `dungeons_enhanced:monster_maze` | 🆕 · ➕ · 🆕 |
| Cầu đường lớn | YUNG's Bridges, chỉ sinh ở biome sông | 🆕 |

## 5. Mt. Gelmir & Volcano Manor — `volcanic_crater`, `volcanic_peaks`, `basalt_cliffs` · hang `cave/mantle_caves`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Pháo đài Gothic đen, nhiều tháp nhọn** | 1. `volcano_manor_fortress.schem` (Abfielder "Dark Fortress") đã có · 2. `dungeons_enhanced:black_citadel` (blackstone, gạch nether; phải sửa độ cao vì vốn sinh ở Nether) · 3. Schematic "Gothic Castle" của MDBpain, 142×117×116, `.schem`: https://www.mc-mod.net/?p=537793 · 4. "Dark Gothic Castle" (blackstone, gạch nether đỏ, sông dung nham) *(chưa xác minh)*: https://www.planetminecraft.com/project/dark-gothic-castle/ | 📐 · 🆕 · 📐 · 📐 |
| **Hang vòm dung nham làm đấu trường** | 1. `cataclysm:burning_arena` (đấu trường Ignis, sinh ở Y=0 nên nằm dưới đất, đúng ý muốn; chưa test trong Lands Between) · 2. `bosses_of_mass_destruction:gauntlet_arena` | ✅ · ✅ |
| Lò rèn dung nham | `cataclysm:soul_black_smith` (đã đạt QA ở Gelmir) · `dungeons_arise:foundry` · `valhelsia_structures:forge` | ✅ · ✅ · 🆕 |
| Tháp đen xoắn ốc | `explorify:black_spiral`: phải sửa cả tag lẫn `start_height` | ✅ |
| Cầu đá tối qua khe dung nham | Không có nguồn nào | 🛠 |
| Tiền đồn đá đen bám sườn núi | `ati_structures:old_fort` (blackstone, basalt) · `repurposed_structures:outpost_nether_brick` · `repurposed_structures:temple_nether_basalt` | ➕ · ➕ · ➕ |

## 6. Mountaintops of the Giants — `wintry_lowlands`, `frozen_cliffs`, `ice_marsh` · hang `cave/frostfire_caves`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Pháo đài đá phủ tuyết, tháp vuông** | 1. **Grim Kingdoms: Lost Structures & Ruins** (`grim-kingdoms-lost-structures-ruins-v1.0.3.jar`): toàn lâu đài và pháo đài tuyết, gồm `winterhold_citadel`, `whitewarden_keep`, `glacierfall_keep`, `snowgrave_citadel`, `frostbloom_bastion`, `shardspire_castle`… · 2. `dungeons_enhanced:castle` · 3. `nova_structures:stray_fort` | ➕ · 🆕 · ➕ |
| **Chảo lửa khổng lồ trên đỉnh núi** | Không có nguồn. Tự xây NBT rồi gắn vào `frozen_cliffs` | 🛠 |
| **Đền bay, cột đá vỡ, đấu trường tròn trên cao** | 1. `dungeons_arise:heavenly_challenger`, `heavenly_conqueror`, `heavenly_rider` (đổi tag sang biome vùng 6) · 2. `floating_islands:shrine` / `tower_island` (Ember's Floating Islands) · 3. Schematic "Ancient Greek Temple" (calcite, diorite), `.schem`, 40×19×25, đúng bản 1.20.1: https://www.mc-mod.net/schematics/ancient-greek-temple-structure-2/ | ✅ · ➕ · 📐 |
| Tường đổ nát vùi trong tuyết | `structory:northern_ruin` (đổi tag) · `repurposed_structures:ruins_land_icy` · `grim_kingdoms:decrown_monolith` | ✅ · ➕ · ➕ |
| Tháp băng đơn độc | `totw_modded:ice` (Towers of the Wild Modded) · `dungeons_enhanced:watch_tower` · `grim_kingdoms:blackridge_watch` | ➕ · 🆕 · ➕ |
| Nhà ngục đóng băng | `cataclysm:frosted_prison` (đã đạt QA ở vùng này) · `dungeons_enhanced:ice_pit` | ✅ · 🆕 |
| Cửa hầm mỏ băng | `dungeons_arise:mining_system` · `repurposed_structures:mineshaft_icy` (nằm hẳn dưới đất) | ✅ · ➕ |

> ⚠️ Grim Kingdoms gõ sai tên biome thành `terralith:frozen_clifs`. Khi ghi đè tag phải sửa thành `terralith:frozen_cliffs`.

## 7. Miquella's Haligtree — `sakura_grove`, `amethyst_rainforest`, `snowy_cherry_grove` · hang `cave/underground_jungle`

| Hạng mục | Đề xuất | Trạng thái |
|---|---|---|
| **Đại thụ hoa trắng–hồng có lối đi quanh thân** | 1. `haligtree_sacred.schem` đã có · 2. "Pink Cherry Blossom Tree Decoration", 110×138×110: https://www.mc-mod.net/schematics/pink-cherry-blossom-tree-decoration/ · 3. "Giant Cherry Blossom Tree", 96×81×77: https://www.mc-mod.net/?p=563508. Các bản này đều không có lối đi, phải tự thêm | 📐 · 📐 · 📐 |
| **Tu viện trắng bám quanh gốc cây** | Schematic "Majestic White Tower" (thạch anh), 123×160×105, lưu ở 1.16.5: https://www.mc-mod.net/schematics/majestic-white-tower/ | 📐 |
| **Phòng vòm rễ cây, hồ nước, hoa đỏ khổng lồ** | Không có nguồn | 🛠 |
| Thị trấn tuyết ở cửa ngõ (giống Ordina) | `towns_and_towers:village_snowy_slopes` · `nova_structures:tavern_snowy` · `ctov:small/village_mountain_alpine` (cần Lithostitched, dùng tag làng vanilla nên khó giới hạn trong một vùng) | ➕ · ➕ · ➕ |
| Nhà nguyện trắng, tháp chuông mảnh | `structory:abandoned_chapel` (tag sẵn đã có `sakura_grove`) · schematic "Medieval Church With White Tree": https://www.mc-mod.net/schematics/medieval-church-with-white-tree/ · `gothic_church:church` | ✅ · 📐 · ➕ |
| Lăng mộ phủ rêu và hoa | `explorify:mausoleum` · `dungeons_enhanced:druid_circle` (tag sẵn đã có cherry_grove) · `philipsruins:ancient_crypt` · `nova_structures:undead_crypt` | ✅ · 🆕 · ➕ · ➕ |
| Trang trí thêm | `nova_structures:tavern_cherry`, `firewatch_tower_cherry` · `floating_islands:cherry_island_with_shrine` | ➕ |

---

## 8. Mod đề xuất thêm vào `mods.json`

Mọi mod dưới đây đều có bản Forge 1.20.1 trên Modrinth: agent đã tải file jar về và đọc nội dung bên trong. Cột "Dùng cho" ghi số vùng.

| Ưu tiên | Mod (slug Modrinth) | File | Dùng cho | Phụ thuộc / lưu ý |
|---|---|---|---|---|
| Cao | Grim Kingdoms: Lost Structures & Ruins (`grim-kingdoms-lost-structures-ruins`) | `…-v1.0.3.jar` | 6 | Phải sửa lỗi gõ `frozen_clifs` |
| Cao | Dungeons and Taverns (`dungeons-and-taverns`) | `dungeons-and-taverns-3.0.3.f.jar` | 1, 2, 3, 4, 7 | Tag `collections/*` dùng chung cho nhiều structure |
| Cao | Repurposed Structures (`repurposed-structures-forge`) | `repurposed_structures-7.1.25+1.20.1-forge.jar` | 3, 5, 6 | LGPL. Có rất nhiều structure, nên tắt bớt trong config |
| Vừa | Grim Kingdoms Vanilla Edition | `…-vanilla-edition-2.0.0.jar` | 1, 3 | Đấu trường cổ, chòi canh |
| Vừa | ATi Structures | `ATi Structures V1.4.7.jar` | 3, 5 | Tag không nằm trong `has_structure/` |
| Vừa | Philips Ruins (`philips-ruins`) | `PhilipsRuins1.20.1-5.7.jar` | 1, 2, 3, 7 | |
| Vừa | Towers of the Wild Modded (`totw-modded`) | `totw_modded-forge-1.20.1-1.0.5.jar` | 6 | |
| Vừa | Ember's Floating Islands (`embers-floating-islands`) | `floating_islands-1.5.3.jar` | 6, 7 | |
| Vừa | Towns and Towers (`towns-and-towers`) | `Towns-and-Towers-1.12-Fabric+Forge.jar` | 7 | Cần cristel-lib. Giấy phép CC-BY-NC-SA |
| Thấp | Moog's Voyager Structures (`moogs-voyager-structures`) | `MoogsVoyagerStructures-universal-1.20-5.1.3.jar` | 1, 2, 4 | Cần moogs-structure-lib. Tag `is_overworld` dùng chung cho hơn 100 structure. MIT |
| Thấp | Camps. Castles. Carriages. (`camps_castles_carriages`) | `camps_castles_carriages-2.3.4.jar` | 1, 4 | |
| Thấp | Underground Villages | `UndergroundVillages-forge-1.20.1-2.1.0.jar` | 2 | MIT |
| Thấp | Epic Dungeons (`epic-dungeons-a-roguelike-minecraft`) | `Epic Dungeons-0.1.04-Forge-1.19-1.20.1.jar` | 4 | Chưa rõ ID nào là cống ngầm |
| Thấp | Castle Shift (`castle-shift`) | `castleshift-0.3.0+1.20.1-forge.jar` | 1 | Biome ghi cứng. LGPL-3.0 |
| Bỏ qua | IDAS | `idas_forge-1.13.0+1.20.1.jar` | — | Kéo theo Create, Quark, Supplementaries và Integrated API, quá nặng |
| Không dùng được | Hostile Villages | — | — | Chỉ có trên CurseForge. Dùng làng overrun của The Graveyard thay thế |

**Đã thêm ngày 29/11/2026** (🆕, chạy QA với 47 mod: 7/7 vùng, 13/13 boss, 12/12 công trình, 0 lỗi): Valhelsia Structures + Valhelsia Core, Dungeons Enhanced + Structure Gel API, Castle Dungeons, Dungeon Crawl, YUNG's Bridges, YUNG's Extras, YUNG's Better Desert Temples, YUNG's Better Jungle Temples, YUNG's Better Witch Huts.
- YUNG's Better Jungle Temples và Better Witch Huts không hợp vùng nào. Có thể gỡ nếu cần modpack nhẹ hơn.
- YUNG's Bridges và YUNG's Extras không có structure ID để gắn tag.

## 9. Những thứ phải tự xây (🛠)

Chưa tìm thấy nguồn miễn phí tải được cho những công trình sau. Nên xây bằng block vanilla rồi xuất ra `.nbt`, giữ mỗi mảnh trong giới hạn 48³:

1. Chiến trường cắm kiếm và cờ rách (Caelid)
2. Cầu đá tối bắc qua khe dung nham (Gelmir)
3. Chảo lửa khổng lồ trên đỉnh núi (Mountaintops)
4. Phòng vòm rễ cây có hồ nước và hoa đỏ (Haligtree)
5. Quảng trường bậc thang dưới chân Erdtree (Leyndell)
6. Cột đá ngập nửa dưới hồ (Liurnia), nếu các mod ở mục 2 chưa đủ

## 10. Lưu ý về giấy phép

- Phần lớn mod để giấy phép All Rights Reserved. Dùng trong modpack riêng thì được, vì `.mrpack` chỉ chứa link tải về Modrinth. Không đóng gói lại file jar.
- mc-mod.net và mcbuild.org chỉ là trang sao chép lại, không ghi giấy phép. Chỉ dùng nội bộ, ghi tên tác giả gốc, và nên tìm trang gốc của tác giả trước khi dùng.
- Các link Planet Minecraft ghi *(chưa xác minh)* cần mở tay để xem có tải được không và tác giả cho phép dùng thế nào.
