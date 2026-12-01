package com.eldenringcore.mechanic;

import com.eldenringcore.boss.EldenBossEntity;
import com.eldenringcore.combat.StatusBuildupManager;
import com.eldenringcore.combat.StatusEffectType;
import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authentic Elden Ring Area Difficulty Scaling & Region Entry Banners:
 * - Maps all 27 Terralith biomes (7 main regions + sub-biomes + underground caves) to their Elden Ring Region Tier.
 * - Displays Region Title + Danger Tier banner only when crossing into a NEW region (no spam between sub-biomes).
 * - Scales non-boss hostile mob HP, Damage, and Armor according to Elden Ring area scaling (Limgrave -> Haligtree).
 * - Adds regional environmental hazards (standing in water in Caelid builds up Scarlet Rot; Mt. Gelmir mobs resist fire).
 */
public class RegionDifficultyManager {
    private static final String TAG_SCALED = "eldenring_region_scaled";
    /** Elden Ring serif for the big region title (assets/eldenring_core/font/elden_heading.json). */
    private static final net.minecraft.resources.ResourceLocation HEADING_FONT =
            new net.minecraft.resources.ResourceLocation(com.eldenringcore.EldenRingCore.MOD_ID, "elden_heading");
    private static final Map<UUID, String> LAST_REGION = new ConcurrentHashMap<>();

    public record RegionProfile(
            String displayName,
            String subtitle,
            ChatFormatting color,
            double hpMult,
            double dmgMult,
            double bonusArmor,
            boolean fireImmuneMobs,
            boolean rotWaterHazard
    ) {}

    private static final RegionProfile LIMGRAVE = new RegionProfile(
            "LIMGRAVE", "Tier I — Vùng Khởi Đầu (Máu x1.0 | Sát thương x1.0)",
            ChatFormatting.GOLD, 1.0, 1.0, 0.0, false, false);
    private static final RegionProfile LIURNIA = new RegionProfile(
            "LIURNIA OF THE LAKES", "Tier II — Vùng Đầm Lầy Ánh Trăng (Máu x1.5 | ST x1.35)",
            ChatFormatting.AQUA, 1.5, 1.35, 2.0, false, false);
    private static final RegionProfile CAELID = new RegionProfile(
            "CAELID", "Tier III — Vùng Đất Đỏ Scarlet Rot (Máu x2.2 | ST x1.75)",
            ChatFormatting.DARK_RED, 2.2, 1.75, 4.0, false, true);
    private static final RegionProfile ALTUS = new RegionProfile(
            "ALTUS PLATEAU", "Tier IV — Cao Nguyên Hoàng Kim (Máu x2.6 | ST x2.0)",
            ChatFormatting.YELLOW, 2.6, 2.0, 6.0, false, false);
    private static final RegionProfile MT_GELMIR = new RegionProfile(
            "MT. GELMIR", "Tier IV — Núi Lửa Dung Nham (Máu x2.8 | ST x2.1 | Kháng Lửa)",
            ChatFormatting.RED, 2.8, 2.1, 6.0, true, false);
    private static final RegionProfile MOUNTAINTOPS = new RegionProfile(
            "MOUNTAINTOPS OF THE GIANTS", "Tier V — Đỉnh Núi Người Khổng Lồ (Máu x3.5 | ST x2.5)",
            ChatFormatting.WHITE, 3.5, 2.5, 10.0, false, false);
    private static final RegionProfile HALIGTREE = new RegionProfile(
            "MIQUELLA'S HALIGTREE", "Tier VI — Vùng Endgame Khó Nhất (Máu x4.5 | ST x3.0)",
            ChatFormatting.LIGHT_PURPLE, 4.5, 3.0, 12.0, false, false);

    private static final Map<String, RegionProfile> PROFILES = new HashMap<>();

    static {
        // Region 1 — Limgrave
        register(LIMGRAVE,
                "eldenring_core:limgrave",
                "terralith:highlands",
                "terralith:forested_highlands",
                "terralith:blooming_plateau",
                "terralith:white_cliffs",
                "terralith:cave/deep_caves");

        // Region 2 — Liurnia of the Lakes
        register(LIURNIA,
                "eldenring_core:liurnia",
                "terralith:moonlight_valley",
                "terralith:orchid_swamp",
                "terralith:moonlight_grove",
                "terralith:cave/crystal_caves");

        // Region 3 — Caelid
        register(CAELID,
                "eldenring_core:caelid",
                "biomesoplenty:wasteland",
                "biomesoplenty:dead_forest",
                "biomesoplenty:wasteland_steppe",
                "terralith:cave/fungal_caves");

        // Region 4 — Altus Plateau / Leyndell
        register(ALTUS,
                "eldenring_core:altus_plateau",
                "regions_unexplored:golden_boreal_taiga",
                "terralith:yellowstone",
                "terralith:haze_mountain",
                "terralith:cave/underground_jungle");

        // Region 5 — Mt. Gelmir / Volcano Manor
        register(MT_GELMIR,
                "eldenring_core:mt_gelmir",
                "terralith:volcanic_crater",
                "biomesoplenty:volcano",
                "biomesoplenty:volcanic_plains",
                "regions_unexplored:scorching_caves");

        // Region 6 — Mountaintops of the Giants
        register(MOUNTAINTOPS,
                "eldenring_core:mountaintops",
                "terralith:frozen_cliffs",
                "regions_unexplored:icy_heights",
                "terralith:ice_marsh",
                "terralith:cave/frostfire_caves");

        // Region 7 — Miquella's Haligtree
        register(HALIGTREE,
                "eldenring_core:haligtree",
                "terralith:sakura_grove",
                "regions_unexplored:magnolia_woodland",
                "terralith:lavender_forest",
                "regions_unexplored:prismachasm");
    }

    private static void register(RegionProfile profile, String... biomeIds) {
        for (String id : biomeIds) {
            PROFILES.put(id, profile);
        }
    }

    @SubscribeEvent
    public void onMobSpawn(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!event.getLevel().dimension().equals(ModWorldgen.LANDS_BETWEEN_LEVEL)) return;
        if (!(event.getEntity() instanceof Monster mob) || mob instanceof EldenBossEntity) return;
        if (mob.getPersistentData().getBoolean(TAG_SCALED)) return;

        String biomeId = getBiomeId(event.getLevel().getBiome(mob.blockPosition()));
        RegionProfile profile = PROFILES.get(biomeId);
        if (profile == null) return;

        mob.getPersistentData().putBoolean(TAG_SCALED, true);

        AttributeInstance maxHp = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHp != null && profile.hpMult() > 1.0) {
            maxHp.setBaseValue(maxHp.getBaseValue() * profile.hpMult());
            mob.setHealth(mob.getMaxHealth());
        }
        AttributeInstance atk = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atk != null && profile.dmgMult() > 1.0) {
            atk.setBaseValue(atk.getBaseValue() * profile.dmgMult());
        }
        AttributeInstance armor = mob.getAttribute(Attributes.ARMOR);
        if (armor != null && profile.bonusArmor() > 0.0) {
            armor.setBaseValue(armor.getBaseValue() + profile.bonusArmor());
        }
        if (profile.fireImmuneMobs()) {
            mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer player)) return;
        if (player.tickCount % 20 != 0) return;

        if (!player.level().dimension().equals(ModWorldgen.LANDS_BETWEEN_LEVEL)) {
            LAST_REGION.remove(player.getUUID());
            return;
        }

        String biomeId = getBiomeId(player.level().getBiome(player.blockPosition()));
        RegionProfile profile = PROFILES.get(biomeId);
        if (profile == null) return;

        String regionKey = profile.displayName();
        String prev = LAST_REGION.put(player.getUUID(), regionKey);
        if (!regionKey.equals(prev)) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 55, 20));
            player.connection.send(new ClientboundSetTitleTextPacket(
                    Component.literal(profile.displayName()).withStyle(profile.color())
                            .withStyle(s -> s.withFont(HEADING_FONT))));
            // Short subtitle under the big title ("Tier IV · Núi Lửa Dung Nham"); the multipliers in the
            // brackets go to the action bar so the subtitle fits small screens.
            String sub = profile.subtitle();
            int cut = sub.indexOf(" (");
            String shortSub = (cut > 0 ? sub.substring(0, cut) : sub).replace(" — ", " · ");
            player.connection.send(new ClientboundSetSubtitleTextPacket(
                    Component.literal(shortSub).withStyle(ChatFormatting.GRAY)));
            if (cut > 0 && sub.endsWith(")")) {
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(
                        Component.literal(sub.substring(cut + 2, sub.length() - 1)).withStyle(profile.color())));
            }
            player.playSound(SoundEvents.AMBIENT_CAVE.get(), 0.7f, 0.85f);
        }

        // Authentic Caelid Hazard: wading in Swamp of Aeonia water builds up Scarlet Rot!
        if (profile.rotWaterHazard() && player.isInWater() && !player.isCreative() && !player.isSpectator()) {
            StatusBuildupManager.addBuildup(player, null, StatusEffectType.SCARLET_ROT, 18.0f);
        }
    }

    private static String getBiomeId(Holder<Biome> holder) {
        return holder.unwrapKey()
                .map(ResourceKey::location)
                .map(ResourceLocation::toString)
                .orElse("");
    }
}
