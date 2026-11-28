package com.eldenringcore.combat;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.config.EldenRingConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.world.item.GloveItem;
import yesman.epicfight.world.item.SkillBookItem;
import yesman.epicfight.world.item.WeaponItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Temporarily hides weapons added by external mods (Epic Fight, Cataclysm, Mowzie's Mobs,
 * Born in Chaos, The Graveyard, Bosses of Mass Destruction, etc.) while keeping all
 * Elden Ring Core and vanilla Minecraft weapons intact.
 *
 * Toggleable via config/eldenring_core-common.toml -> hideExternalModWeapons.
 */
public final class ExternalWeaponFilter {
    private static final Set<String> EXPLICIT_EXTERNAL_WEAPONS = Set.of(
            // Epic Fight
            "epicfight:bokken",
            "epicfight:glove",
            "epicfight:uchigatana",
            // L_Ender's Cataclysm
            "cataclysm:ancient_spear",
            "cataclysm:astrape",
            "cataclysm:athame",
            "cataclysm:azure_sea_shield",
            "cataclysm:black_steel_axe",
            "cataclysm:black_steel_sword",
            "cataclysm:black_steel_targe",
            "cataclysm:brontes",
            "cataclysm:bulwark_of_the_flame",
            "cataclysm:ceraunus",
            "cataclysm:coral_bardiche",
            "cataclysm:coral_spear",
            "cataclysm:cursed_bow",
            "cataclysm:final_fractal",
            "cataclysm:gauntlet_of_bulwark",
            "cataclysm:gauntlet_of_guard",
            "cataclysm:gauntlet_of_maelstrom",
            "cataclysm:infernal_forge",
            "cataclysm:khopesh",
            "cataclysm:laser_gatling",
            "cataclysm:meat_shredder",
            "cataclysm:soul_render",
            "cataclysm:the_annihilator",
            "cataclysm:the_immolator",
            "cataclysm:the_incinerator",
            "cataclysm:tidal_claws",
            "cataclysm:void_assault_shoulder_weapon",
            "cataclysm:void_forge",
            "cataclysm:wither_assault_shoulder_weapon",
            "cataclysm:wrath_of_the_desert",
            "cataclysm:zweiender",
            // Mowzie's Mobs
            "mowziesmobs:blowgun",
            "mowziesmobs:earthrend_gauntlet",
            "mowziesmobs:ice_crystal",
            "mowziesmobs:naga_fang_dagger",
            "mowziesmobs:sculptor_staff",
            "mowziesmobs:spear",
            "mowziesmobs:wrought_axe",
            // Bosses of Mass Destruction
            "bosses_of_mass_destruction:earthdive_spear",
            // The Graveyard
            "graveyard:black_bone_staff",
            "graveyard:bone_dagger",
            "graveyard:cyan_bone_staff",
            "graveyard:purple_bone_staff",
            "graveyard:red_bone_staff",
            "graveyard:white_bone_staff",
            // Born in Chaos
            "born_in_chaos_v1:bonescaller_staff",
            "born_in_chaos_v1:carrot_sword",
            "born_in_chaos_v1:dark_ritual_dagger",
            "born_in_chaos_v1:darkwarblade",
            "born_in_chaos_v1:frostbitten_blade",
            "born_in_chaos_v1:great_reaper_axe",
            "born_in_chaos_v1:intoxicating_dagger",
            "born_in_chaos_v1:nightmare_scythe",
            "born_in_chaos_v1:nut_hammer",
            "born_in_chaos_v1:pumpkinhandgun",
            "born_in_chaos_v1:pumpkinstaffa",
            "born_in_chaos_v1:sharpened_dark_metal_sword",
            "born_in_chaos_v1:shell_mace",
            "born_in_chaos_v1:skullbreaker_hammer",
            "born_in_chaos_v1:soul_cutlass",
            "born_in_chaos_v1:soulbane",
            "born_in_chaos_v1:spider_bite_sword",
            "born_in_chaos_v1:spiritual_sword",
            "born_in_chaos_v1:staff_of_magic_arrows",
            "born_in_chaos_v1:staffof_blindness",
            "born_in_chaos_v1:stop_hammer",
            "born_in_chaos_v1:supreme_measure",
            "born_in_chaos_v1:sweet_axe",
            "born_in_chaos_v1:sweet_sword",
            "born_in_chaos_v1:trident_hayfork",
            "born_in_chaos_v1:wood_splitter_axe"
    );

    private static final String[] NON_WEAPON_PATH_HINTS = {
            "spawn_egg", "_eye", "skillbook", "ingot", "nugget", "shard",
            "helmet", "chestplate", "leggings", "boots", "helm", "robe",
            "pants", "hat", "mask", "music_disc", "bucket", "arrow", "dart",
            "bullet", "icon", "template", "charm", "amulet", "necklace", "ring", "belt"
    };

    private static final String[] WEAPON_PATH_HINTS = {
            "sword", "blade", "dagger", "spear", "tachi", "katana", "scythe",
            "halberd", "shield", "targe", "bow", "gauntlet", "hammer", "mace",
            "bardiche", "cutlass", "staff", "weapon", "hayfork",
            "blowgun", "handgun", "gatling", "shredder", "axe"
    };

    private ExternalWeaponFilter() {
    }

    public static boolean isHiddenExternalWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return isHiddenExternalWeapon(stack.getItem());
    }

    public static boolean isHiddenExternalWeapon(Item item) {
        if (item == null || item == Items.AIR || !EldenRingConfig.isHideExternalModWeaponsEnabled()) {
            return false;
        }

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) {
            return false;
        }

        String namespace = id.getNamespace();
        if ("minecraft".equals(namespace) || EldenRingCore.MOD_ID.equals(namespace)) {
            return false;
        }

        String fullId = id.toString();
        if (EXPLICIT_EXTERNAL_WEAPONS.contains(fullId)) {
            return true;
        }

        // Never hide blocks, armor, spawn eggs, utility mining/farming tools, records, potions, buckets, skill books
        if (item instanceof BlockItem
                || item instanceof ArmorItem
                || item instanceof SpawnEggItem
                || item instanceof PickaxeItem
                || item instanceof ShovelItem
                || item instanceof HoeItem
                || item instanceof RecordItem
                || item instanceof PotionItem
                || item instanceof BucketItem
                || item instanceof SkillBookItem) {
            return false;
        }

        String path = id.getPath().toLowerCase(Locale.ROOT);
        for (String nonWeapon : NON_WEAPON_PATH_HINTS) {
            if (path.contains(nonWeapon)) {
                return false;
            }
        }

        // Standard Minecraft + Epic Fight weapon class checks
        if (item instanceof SwordItem
                || item instanceof AxeItem
                || item instanceof TridentItem
                || item instanceof ProjectileWeaponItem
                || item instanceof ShieldItem
                || item instanceof WeaponItem
                || item instanceof GloveItem) {
            return true;
        }

        // Any external item that grants mainhand attack damage (catches custom boss melee weapons)
        try {
            if (item.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND).containsKey(Attributes.ATTACK_DAMAGE)) {
                return true;
            }
        } catch (Throwable ignored) {
            // Some third-party items read config lazily; fall back to path hints below.
        }

        for (String hint : WEAPON_PATH_HINTS) {
            if (path.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    public static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (!EldenRingConfig.isHideExternalModWeaponsEnabled()) {
            return;
        }
        List<ItemStack> toRemove = new ArrayList<>();
        for (Map.Entry<ItemStack, CreativeModeTab.TabVisibility> entry : event.getEntries()) {
            if (isHiddenExternalWeapon(entry.getKey())) {
                toRemove.add(entry.getKey());
            }
        }
        if (!toRemove.isEmpty()) {
            for (ItemStack stack : toRemove) {
                event.getEntries().remove(stack);
            }
            EldenRingCore.LOGGER.debug("Filtered {} external weapon(s) from creative tab {}",
                    toRemove.size(), event.getTabKey().location());
        }
    }

    public static void onLivingDrops(LivingDropsEvent event) {
        if (!EldenRingConfig.isHideExternalModWeaponsEnabled()) {
            return;
        }
        event.getDrops().removeIf(itemEntity -> isHiddenExternalWeapon(itemEntity.getItem()));
    }
}
