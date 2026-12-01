# Ngoại hình vũ khí

Trước khi mô tả, vẽ hoặc chỉnh model một vũ khí Elden Ring, tìm và xem ảnh mẫu trên mạng của đúng vũ khí trong game. Ghi lại đường dẫn nguồn trong tài liệu art. Nếu người dùng gửi ảnh, đối chiếu thêm với ảnh đó. Bám theo dáng tổng thể, tỷ lệ, chất liệu và chi tiết nhận diện nhìn thấy được khi chuyển sang phong cách Minecraft. Nếu chưa có ảnh đủ rõ, tìm thêm nguồn trước khi mô tả.

# Quyết định đã thống nhất (Team & Agent tuân thủ chung)

1. **Chiến lược vũ khí**:
   - Dùng trực tiếp kho vũ khí có sẵn từ các mod trong modpack (**Weapons of Miracles**, **Epic Fight**, **L_Ender's Cataclysm**, **Mowzie's Mobs**, **Born in Chaos**, **The Graveyard**, **Bosses of Mass Destruction**) để tiết kiệm thời gian và đảm bảo chất lượng model/animation.
   - **Không ẩn vũ khí mod ngoài** (đã gỡ bộ lọc `ExternalWeaponFilter` / `RecipeManagerMixin` / `EldenJeiPlugin`).
   - **Không gen tự động hàng loạt vũ khí** (đã loại bỏ hẳn bộ 84 vũ khí Arsenal tự sinh).
   - Trong `eldenring_core` chỉ giữ **17 vũ khí đặc trưng Elden Ring** (model 3D `.obj` dày khối, tắt `emissive_ambient`, có 10 kỹ năng Ash of War phím `V` và nâng cấp Smithing/Somber).
2. **Combat & Phím điều khiển Epic Fight (`20.15.2`)**:
   - Giữ cơ chế bật/tắt Combat Mode bằng phím **`R`** kết hợp `preference_work = "SWITCH_MODE"` (`epicfight-client.toml`) và `enable_player_vanilla_model = false`.
   - Phím combat chuẩn không xung đột: **`R`** (Toggle Combat), **`Left Alt`** (Né đòn), **`G`** (Lock-On), **`K`** (Skill GUI), **`V`** (Ash of War), chuột phải ưu tiên đỡ khiên khi tay phụ cầm khiên.
3. **Nền tảng & Build**:
   - Minecraft `1.20.1` • Forge `47.4.4` • JDK 17 • Gradle Wrapper cố định ở **`8.8`** (không nâng lên Gradle 9 vì không tương thích ForgeGradle 6).
   - Giữ đủ 77 mod ghim trong `modpack/mods.json` (mod boss theo vùng: Cult of Azazel → Gelmir, Hadean Breathe + VzlingLib → Caelid, Bosses of Miracle → Haligtree, Bosses'Rise → Liurnia và các vùng khác, Ember and Icicle → Giants/Gelmir, Nightfall Invade → Limgrave kèm EpicFight-Nightfall, Combat Evolution, EpicFight-Extra, Invincible Lib, Avalon; mod chỉ có trên CurseForge ghi `"source": "curseforge"` và lấy qua Curse Maven; GeckoLib 4.8.6; nhiệm vụ FTB Quests + FTB Library + FTB Teams + Architectury, sách nhiệm vụ sinh bằng `python scripts/gen_quests.py`; Waystones (cổng dịch chuyển lưu tọa độ, dùng Balm); Packet Fixer (bắt buộc: nhiều mod làm gói đăng ký kênh vượt 32767 byte); End Remastered (12 mắt = Great Rune, cổng End ở Elden Throne); The End: Nullscape, MES + Moog's Structure Lib, End's Phantasm (End Hub thay đảo chính, không dùng YUNG's Better End Island); thêm 4 mod phím: Searchables, Controlling, Balm, Default Options; 4 mod biome: TerraBlender, GlitchCore, Biomes O' Plenty, Regions Unexplored — biome mod dùng cho Lands Between qua `regions` trong `scripts/structure_plan.json`) (gồm `Weapons of Miracles`, `KeyVision`, `Oculus`, `Embeddium`, `VN Translate Mods` + resource pack `eldenring_vi_vn`, và 11 mod công trình lấy từ Shattered Ring: Valhelsia Structures/Core, Dungeons Enhanced + Structure Gel API, Castle Dungeons, Dungeon Crawl, YUNG's Bridges/Extras/Better Desert Temples/Better Jungle Temples/Better Witch Huts).
   - Công trình theo vùng do `scripts/structure_plan.json` quyết định: boss/hầm ngục sinh đúng 1 lần tại tọa độ cố định (placement `eldenring_core:fixed`, chỉ trong Lands Between), công trình phụ sinh tự do nhưng khóa trong vùng, đồ lạc tông bị tắt. Sửa file kế hoạch rồi chạy `python scripts/gen_structure_worldgen.py`; không sửa tay các file trong datapack `eldenring_worldgen` mà script sinh ra (danh sách ở `scripts/structure_worldgen_manifest.json`). `scripts/run_full_qa_test.py` (seed cố định) kiểm tra đủ kế hoạch.
4. **Trọng tâm phát triển tiếp theo**:
   - Hoàn thiện **Map Lands Between** và gắn lại tọa độ 13 Boss, Site of Grace, Fog Gate và loot theo map chốt cuối.
