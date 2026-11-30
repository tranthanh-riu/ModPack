package com.eldenringcore.mechanic;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModAttributes;
import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Region climate of the Lands Between. Each hazard is a 0-100 meter kept per player that fills
 * while the player stays in its region and drains outside it or with the right counter:
 * <ul>
 *   <li>Mt. Gelmir - Heat: faster next to lava/magma; water, rain or Fire Resistance cool down.
 *       Full: burns 1 heart every 2 s.</li>
 *   <li>Mountaintops of the Giants / snowy part of the Haligtree - Cold: drives the vanilla freeze overlay and slow;
 *       a fire, campfire or lava nearby warms up, each leather armour piece slows the chill.
 *       Full: 1 heart every 2 s.</li>
 *   <li>Caelid - Scarlet Rot in the air: slow build-up. Full: Wither II for 8 s, then partly resets.</li>
 *   <li>Liurnia - Damp: wading in deep water slows you (no damage); night fog is client side.</li>
 * </ul>
 * "Medium" tuning: an untreated meter fills in about 75 s (Caelid about 150 s).
 * The meters are synced as player attributes (ModAttributes) and drawn by HazardBarsOverlay.
 */
public class EnvironmentHazardManager {
    private static final String TAG = "eldenring_env";
    private static final int STEP_TICKS = 10;
    private static final float FILL = 100.0f / (75 * 20 / STEP_TICKS);   // ~0.67 per step
    private static final float DRAIN = 2.0f;
    private static final float RECOVER = 4.0f;
    private static final int FREEZE_MAX = 139; // vanilla fully frozen = 140; stay below so vanilla deals no extra damage

    private static final TagKey<Biome> GELMIR = region("region/gelmir");
    private static final TagKey<Biome> GIANTS = region("region_surface/giants");
    private static final TagKey<Biome> HALIGTREE = region("region_surface/haligtree");
    private static final TagKey<Biome> CAELID = region("region_surface/caelid");
    private static final TagKey<Biome> LIURNIA = region("region_surface/liurnia");

    private static TagKey<Biome> region(String path) {
        return TagKey.create(Registries.BIOME, new ResourceLocation(EldenRingCore.MOD_ID, path));
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData().getCompound(TAG);
        boolean active = player.level().dimension().equals(ModWorldgen.LANDS_BETWEEN_LEVEL)
                && !player.isCreative() && !player.isSpectator();
        float cold = data.getFloat("cold");

        // Vanilla thaws 2 ticks every tick, so the cold meter is re-applied every tick.
        if (active && cold > 0) {
            int frozen = Math.min(FREEZE_MAX, Math.round(cold / 100.0f * FREEZE_MAX));
            player.setTicksFrozen(Math.max(player.getTicksFrozen(), frozen));
        }
        if (player.tickCount % STEP_TICKS != 0) {
            return;
        }
        if (!active) {
            if (!data.isEmpty()) {
                player.getPersistentData().remove(TAG);
            }
            publish(player, 0, 0, 0);
            return;
        }

        var biome = player.level().getBiome(player.blockPosition());
        float heat = data.getFloat("heat");
        float rot = data.getFloat("rot");
        boolean hurtTick = player.tickCount % 40 == 0;

        // --- Heat (Mt. Gelmir)
        boolean cooled = player.isInWaterRainOrBubble() || player.hasEffect(MobEffects.FIRE_RESISTANCE);
        if (cooled) {
            heat -= RECOVER;
        } else if (biome.is(GELMIR)) {
            heat += FILL * (nearHeat(player, true) ? 2.5f : 1.0f);
        } else {
            heat -= DRAIN;
        }
        heat = clamp(heat);
        if (heat >= 100 && hurtTick) {
            player.hurt(player.damageSources().onFire(), 2.0f);
            ((ServerLevel) player.level()).sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.3, 0.5, 0.3, 0.01);
        }

        // --- Cold (Mountaintops of the Giants, Haligtree)
        // Haligtree: only its snowy edge is cold, the cherry groves are mild.
        if (biome.is(GIANTS) || (biome.is(HALIGTREE) && biome.value().coldEnoughToSnow(player.blockPosition()))) {
            cold += nearHeat(player, false) ? -RECOVER : FILL * (1.0f - 0.2f * leatherPieces(player));
        } else {
            cold -= DRAIN;
        }
        cold = clamp(cold);
        if (cold >= 100 && hurtTick) {
            player.hurt(player.damageSources().freeze(), 2.0f);
        }

        // --- Scarlet Rot in the air (Caelid). Standing in Caelid water is handled by RegionDifficultyManager.
        if (biome.is(CAELID)) {
            rot += FILL * 0.5f;
        } else {
            rot -= DRAIN;
        }
        rot = clamp(rot);
        if (rot >= 100) {
            player.addEffect(new MobEffectInstance(MobEffects.WITHER, 160, 1));
            ((ServerLevel) player.level()).sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 1.2, player.getZ(), 25, 0.6, 0.6, 0.6, 0.05);
            player.playNotifySound(SoundEvents.SPIDER_HURT, net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 0.5f);
            rot = 40;
        }

        // --- Damp (Liurnia): deep water drags you down.
        if (biome.is(LIURNIA) && player.isInWater()
                && player.level().getFluidState(player.blockPosition().below()).is(FluidTags.WATER)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false, true));
        }

        data.putFloat("heat", heat);
        data.putFloat("cold", cold);
        data.putFloat("rot", rot);
        player.getPersistentData().put(TAG, data);

        publish(player, heat, cold, rot);
    }

    /** Pushes the meters to the synced attributes that the client HUD draws. */
    private static void publish(ServerPlayer player, float heat, float cold, float rot) {
        set(player, ModAttributes.HEAT.get(), heat);
        set(player, ModAttributes.COLD.get(), cold);
        set(player, ModAttributes.ROT.get(), rot);
    }

    private static void set(ServerPlayer player, net.minecraft.world.entity.ai.attributes.Attribute attribute, float value) {
        AttributeInstance inst = player.getAttribute(attribute);
        if (inst != null && Math.abs(inst.getBaseValue() - value) > 0.01) {
            inst.setBaseValue(value);
        }
    }

    private static float clamp(float v) {
        return Math.max(0.0f, Math.min(100.0f, v));
    }

    /** Lava/magma (Gelmir heat boost) or any fire source (warming up in the cold) within 4 blocks. */
    private static boolean nearHeat(ServerPlayer player, boolean lavaOnly) {
        BlockPos centre = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-4, -2, -4), centre.offset(4, 2, 4))) {
            BlockState state = player.level().getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA) || state.is(Blocks.MAGMA_BLOCK)) {
                return true;
            }
            if (!lavaOnly && (state.is(BlockTags.FIRE) || (state.is(BlockTags.CAMPFIRES) && state.getValue(CampfireBlock.LIT)))) {
                return true;
            }
        }
        return false;
    }

    private static int leatherPieces(ServerPlayer player) {
        int n = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.getItem() instanceof ArmorItem armor && armor.getMaterial() == ArmorMaterials.LEATHER) {
                n++;
            }
        }
        return n;
    }
}
