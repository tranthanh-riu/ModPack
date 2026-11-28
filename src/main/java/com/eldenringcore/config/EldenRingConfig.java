package com.eldenringcore.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

public final class EldenRingConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final ForgeConfigSpec.BooleanValue HIDE_EXTERNAL_MOD_WEAPONS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("Elden Ring Core - General Gameplay & Testing Configuration").push("weapons");
        HIDE_EXTERNAL_MOD_WEAPONS = builder
                .comment(
                        "Temporarily hide weapons from external mods (Epic Fight, Cataclysm, Mowzie's Mobs,",
                        "Born in Chaos, The Graveyard, Bosses of Mass Destruction) from Creative tabs, JEI,",
                        "crafting recipes, and mob drops so only Elden Ring Core & vanilla weapons appear.",
                        "Set to false to restore external mod weapons."
                )
                .define("hideExternalModWeapons", true);
        builder.pop();
        COMMON_SPEC = builder.build();
    }

    private EldenRingConfig() {
    }

    public static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, COMMON_SPEC);
    }

    public static boolean isHideExternalModWeaponsEnabled() {
        return !COMMON_SPEC.isLoaded() || HIDE_EXTERNAL_MOD_WEAPONS.get();
    }
}
