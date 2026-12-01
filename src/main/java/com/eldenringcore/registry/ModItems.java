package com.eldenringcore.registry;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.combat.AshOfWarType;
import com.eldenringcore.combat.EldenWeaponItem;
import com.eldenringcore.combat.StatusEffectType;
import com.eldenringcore.mechanic.CeruleanFlaskItem;
import com.eldenringcore.mechanic.CrimsonFlaskItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, EldenRingCore.MOD_ID);

    // Starter & Multi-Style 2D Minecraft Weapons (wired to Epic Fight movesets via capability JSON!)
    public static final RegistryObject<Item> UCHIGATANA = ITEMS.register("uchigatana",
            () -> new EldenWeaponItem(Tiers.IRON, 4, -2.0f,
                    new Item.Properties().rarity(Rarity.RARE).durability(850),
                    AshOfWarType.TRANSIENT_MOONLIGHT, StatusEffectType.BLEED, 24.0f, 16.0f));

    public static final RegistryObject<Item> CLAYMORE = ITEMS.register("claymore",
            () -> new EldenWeaponItem(Tiers.IRON, 6, -2.7f,
                    new Item.Properties().rarity(Rarity.RARE).durability(1050),
                    AshOfWarType.BLOODHOUNDS_FINESSE, StatusEffectType.NONE, 0.0f, 26.0f));

    public static final RegistryObject<Item> SWORD_OF_NIGHT_AND_FLAME = ITEMS.register("sword_of_night_and_flame",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 6, -2.3f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.TAKERS_FLAMES, StatusEffectType.FROSTBITE, 20.0f, 22.0f));

    public static final RegistryObject<Item> ELEONORAS_POLEBLADE = ITEMS.register("eleonoras_poleblade",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 5, -1.85f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.CORPSE_PILER, StatusEffectType.BLEED, 30.0f, 22.0f));

    public static final RegistryObject<Item> REDUVIA = ITEMS.register("reduvia",
            () -> new EldenWeaponItem(Tiers.DIAMOND, 3, -1.4f,
                    new Item.Properties().rarity(Rarity.RARE).fireResistant(),
                    AshOfWarType.CORPSE_PILER, StatusEffectType.BLEED, 34.0f, 10.0f));

    public static final RegistryObject<Item> WINGED_SCYTHE = ITEMS.register("winged_scythe",
            () -> new EldenWeaponItem(Tiers.DIAMOND, 7, -2.6f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.GOLDEN_VOW, StatusEffectType.BLEED, 26.0f, 24.0f));

    public static final RegistryObject<Item> BUCKLER_SHIELD = ITEMS.register("buckler_shield",
            () -> new ShieldItem(new Item.Properties().rarity(Rarity.UNCOMMON).durability(480)));

    // Wave 1 Elden Ring Weapons (3D Custom Models + Ash of War + FP + Status Build-up)
    public static final RegistryObject<Item> RIVERS_OF_BLOOD = ITEMS.register("rivers_of_blood",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 5, -2.1f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.CORPSE_PILER, StatusEffectType.BLEED, 28.0f, 18.0f));

    public static final RegistryObject<Item> MOONVEIL = ITEMS.register("moonveil",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 5, -2.0f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.TRANSIENT_MOONLIGHT, StatusEffectType.BLEED, 18.0f, 20.0f));

    public static final RegistryObject<Item> DARK_MOON_GREATSWORD = ITEMS.register("dark_moon_greatsword",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 8, -2.8f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.MOONLIGHT_WAVE, StatusEffectType.FROSTBITE, 32.0f, 34.0f));

    public static final RegistryObject<Item> HAND_OF_MALENIA = ITEMS.register("hand_of_malenia",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 6, -1.9f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.WATERFOWL_DANCE, StatusEffectType.BLEED, 22.0f, 22.0f));

    // Wave 2 Elden Ring Weapons (Part 2 - Weapons & Combat)
    public static final RegistryObject<Item> BLASPHEMOUS_BLADE = ITEMS.register("blasphemous_blade",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 8, -2.7f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.TAKERS_FLAMES, StatusEffectType.NONE, 0.0f, 32.0f));

    public static final RegistryObject<Item> STARSCOURGE_GREATSWORD = ITEMS.register("starscourge_greatsword",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 10, -3.0f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.STARCALLER_CRY, StatusEffectType.NONE, 0.0f, 42.0f));

    public static final RegistryObject<Item> MALIKETHS_BLACK_BLADE = ITEMS.register("malikeths_black_blade",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 10, -2.9f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.DESTINED_DEATH, StatusEffectType.NONE, 0.0f, 40.0f));

    public static final RegistryObject<Item> BLOODHOUNDS_FANG = ITEMS.register("bloodhounds_fang",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 7, -2.5f,
                    new Item.Properties().rarity(Rarity.RARE).fireResistant(),
                    AshOfWarType.BLOODHOUNDS_FINESSE, StatusEffectType.BLEED, 26.0f, 30.0f));

    public static final RegistryObject<Item> GOLDEN_HALBERD = ITEMS.register("golden_halberd",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 8, -2.8f,
                    new Item.Properties().rarity(Rarity.RARE).fireResistant(),
                    AshOfWarType.GOLDEN_VOW, StatusEffectType.NONE, 0.0f, 34.0f));

    public static final RegistryObject<Item> BOLT_OF_GRANSAX = ITEMS.register("bolt_of_gransax",
            () -> new EldenWeaponItem(Tiers.NETHERITE, 6, -2.4f,
                    new Item.Properties().rarity(Rarity.EPIC).fireResistant(),
                    AshOfWarType.ANCIENT_LIGHTNING_SPEAR, StatusEffectType.NONE, 0.0f, 28.0f));

    // Flasks & Upgrade Materials
    public static final RegistryObject<Item> FLASK_OF_CRIMSON_TEARS = ITEMS.register("flask_of_crimson_tears",
            () -> new CrimsonFlaskItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<Item> FLASK_OF_CERULEAN_TEARS = ITEMS.register("flask_of_cerulean_tears",
            () -> new CeruleanFlaskItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<Item> SMITHING_STONE = ITEMS.register("smithing_stone",
            () -> new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<Item> SOMBER_SMITHING_STONE = ITEMS.register("somber_smithing_stone",
            () -> new Item(new Item.Properties().rarity(Rarity.RARE)));

    // Remembrances: dropped by the bosses, crafted into their weapons (recipes in data/eldenring_core/recipes)
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_FELL_OMEN = remembrance("remembrance_of_the_fell_omen", BLOODHOUNDS_FANG);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_FULL_MOON_QUEEN = remembrance("remembrance_of_the_full_moon_queen", MOONVEIL);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_STARSCOURGE = remembrance("remembrance_of_the_starscourge", STARSCOURGE_GREATSWORD);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_OMEN_KING = remembrance("remembrance_of_the_omen_king", BOLT_OF_GRANSAX);
    public static final RegistryObject<Item> REMEMBRANCE_OF_HOARAH_LOUX = remembrance("remembrance_of_hoarah_loux", GOLDEN_HALBERD);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_BLOOD_LORD = remembrance("remembrance_of_the_blood_lord", RIVERS_OF_BLOOD);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_BLASPHEMOUS = remembrance("remembrance_of_the_blasphemous", BLASPHEMOUS_BLADE);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_FLAME_OF_RUIN = remembrance("remembrance_of_the_flame_of_ruin", BLASPHEMOUS_BLADE);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_ACCURSED = remembrance("remembrance_of_the_accursed", DARK_MOON_GREATSWORD);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_ROT_GODDESS = remembrance("remembrance_of_the_rot_goddess", HAND_OF_MALENIA);
    public static final RegistryObject<Item> REMEMBRANCE_OF_THE_BLACK_BLADE = remembrance("remembrance_of_the_black_blade", MALIKETHS_BLACK_BLADE);
    public static final RegistryObject<Item> ELDEN_REMEMBRANCE = remembrance("elden_remembrance", DARK_MOON_GREATSWORD, SOMBER_SMITHING_STONE);

    @SafeVarargs
    private static RegistryObject<Item> remembrance(String name, RegistryObject<? extends Item>... results) {
        return ITEMS.register(name, () -> new com.eldenringcore.mechanic.RemembranceItem(
                new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant(), java.util.List.of(results)));
    }

    // Block Items
    public static final RegistryObject<Item> SITE_OF_GRACE_ITEM = ITEMS.register("site_of_grace",
            () -> new BlockItem(ModBlocks.SITE_OF_GRACE.get(), new Item.Properties().rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> FOG_GATE_ITEM = ITEMS.register("fog_gate",
            () -> new BlockItem(ModBlocks.FOG_GATE.get(), new Item.Properties().rarity(Rarity.RARE)));

    public static final RegistryObject<Item> BOSS_ARENA_CONTROLLER_ITEM = ITEMS.register("boss_arena_controller",
            () -> new BlockItem(ModBlocks.BOSS_ARENA_CONTROLLER.get(), new Item.Properties().rarity(Rarity.EPIC)));

    // Boss Spawn Eggs (Waves 1-4: all 13 Elden Ring Bosses)
    public static final RegistryObject<Item> MARGIT_SPAWN_EGG = ITEMS.register("margit_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.MARGIT, 0x3D352E, 0xD4AF37, new Item.Properties()));
    public static final RegistryObject<Item> TREE_SENTINEL_SPAWN_EGG = ITEMS.register("tree_sentinel_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.TREE_SENTINEL, 0xC9A227, 0x5C4813, new Item.Properties()));
    public static final RegistryObject<Item> GODRICK_SPAWN_EGG = ITEMS.register("godrick_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.GODRICK, 0x6B1D1D, 0xD4AF37, new Item.Properties()));
    public static final RegistryObject<Item> RENNALA_SPAWN_EGG = ITEMS.register("rennala_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.RENNALA, 0x1A2A4A, 0x7EC8E3, new Item.Properties()));
    public static final RegistryObject<Item> RADAHN_SPAWN_EGG = ITEMS.register("radahn_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.RADAHN, 0x4A1828, 0x9B59B6, new Item.Properties()));
    public static final RegistryObject<Item> MORGOTT_SPAWN_EGG = ITEMS.register("morgott_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.MORGOTT, 0x4E4234, 0xFFD700, new Item.Properties()));
    public static final RegistryObject<Item> RYKARD_SPAWN_EGG = ITEMS.register("rykard_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.RYKARD, 0x5A1A1A, 0xFF5722, new Item.Properties()));
    public static final RegistryObject<Item> MOHG_SPAWN_EGG = ITEMS.register("mohg_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.MOHG, 0x1A0A0A, 0xB71C1C, new Item.Properties()));
    public static final RegistryObject<Item> FIRE_GIANT_SPAWN_EGG = ITEMS.register("fire_giant_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.FIRE_GIANT, 0x8D3B24, 0xFF9800, new Item.Properties()));
    public static final RegistryObject<Item> MALENIA_SPAWN_EGG = ITEMS.register("malenia_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.MALENIA, 0xC62828, 0xFFD54F, new Item.Properties()));
    public static final RegistryObject<Item> MALIKETH_SPAWN_EGG = ITEMS.register("maliketh_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.MALIKETH, 0x121212, 0xD32F2F, new Item.Properties()));
    public static final RegistryObject<Item> GODFREY_SPAWN_EGG = ITEMS.register("godfrey_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.GODFREY, 0xD7CCC8, 0xFFC107, new Item.Properties()));
    public static final RegistryObject<Item> RADAGON_SPAWN_EGG = ITEMS.register("radagon_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.RADAGON, 0x262626, 0xFFE082, new Item.Properties()));
}
