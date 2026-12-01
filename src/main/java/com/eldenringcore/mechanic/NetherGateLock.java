package com.eldenringcore.mechanic;

import com.eldenringcore.EldenRingCore;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The Nether ("hell") opens in step with the journey: a player can only travel to it after the boss
 * of the region before Mt. Gelmir (Morgott, Altus Plateau) has died near them. Until then any Nether
 * portal just refuses to take them, with a hint. Creative/spectator players are never blocked.
 * The unlock is stored in the player's persistent data, so it survives death and relogs.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID)
public final class NetherGateLock {
    /** Killing this boss (or being within {@link #SHARE_RADIUS} blocks when it dies) unlocks the Nether. */
    private static final ResourceLocation KEY_BOSS = new ResourceLocation(EldenRingCore.MOD_ID, "morgott");
    private static final String TAG = "eldenring_nether_unlocked";
    private static final double SHARE_RADIUS = 96;

    private NetherGateLock() {
    }

    private static CompoundTag data(Player player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) {
            root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        }
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    public static boolean isUnlocked(Player player) {
        return data(player).getBoolean(TAG);
    }

    @SubscribeEvent
    public static void onBossDeath(LivingDeathEvent event) {
        Entity dead = event.getEntity();
        if (dead.level().isClientSide() || !KEY_BOSS.equals(ForgeRegistries.ENTITY_TYPES.getKey(dead.getType()))) {
            return;
        }
        for (Player player : dead.level().players()) {
            if (player.distanceToSqr(dead) <= SHARE_RADIUS * SHARE_RADIUS && !isUnlocked(player)) {
                data(player).putBoolean(TAG, true);
                player.sendSystemMessage(Component.literal("Cánh cổng địa ngục đã thức tỉnh. Giờ bạn có thể vào Nether.")
                        .withStyle(ChatFormatting.RED));
            }
        }
    }

    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (!event.getDimension().equals(Level.NETHER) || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.isCreative() || player.isSpectator() || isUnlocked(player)) {
            return;
        }
        event.setCanceled(true);
        player.displayClientMessage(Component.literal("Cánh cổng địa ngục còn ngủ yên — hạ Morgott ở Altus Plateau trước.")
                .withStyle(ChatFormatting.DARK_RED), true);
    }
}
