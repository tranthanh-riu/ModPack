package com.eldenringcore.mechanic;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModWorldgen;
import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Brings players into the Lands Between without any command: on their first login they are sent to
 * the Limgrave start point (south of Stormveil, so they walk up to the castle), the seven region
 * Sites of Grace are registered, and their respawn point is set there, so dying without a bed also
 * brings them back to Limgrave instead of the vanilla overworld. /eldenstory enter_world does the same.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID)
public final class LandsBetweenEntry {
    private static final String TAG = "eldenring_entered_lands_between";
    /** Start point: this far south of the Limgrave centre (the castle and the Godrick arena sit at the centre). */
    private static final int START_SOUTH = 600;
    private static final String[][] REGIONS = {
            {"limgrave", "grace.eldenring_core.region.limgrave"},
            {"liurnia", "grace.eldenring_core.region.liurnia"},
            {"caelid", "grace.eldenring_core.region.caelid"},
            {"altus", "grace.eldenring_core.region.altus"},
            {"gelmir", "grace.eldenring_core.region.gelmir"},
            {"giants", "grace.eldenring_core.region.giants"},
            {"haligtree", "grace.eldenring_core.region.haligtree"}};

    private LandsBetweenEntry() {
    }

    private static CompoundTag data(Player player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) {
            root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        }
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !data(player).getBoolean(TAG)
                && player.server.getLevel(ModWorldgen.LANDS_BETWEEN_LEVEL) != null) {
            enter(player);
        }
    }

    /** Teleports the player to the Limgrave start and makes it their respawn point. False without the dimension. */
    public static boolean enter(ServerPlayer player) {
        ServerLevel lb = player.server.getLevel(ModWorldgen.LANDS_BETWEEN_LEVEL);
        if (lb == null) {
            return false;
        }
        String dim = ModWorldgen.LANDS_BETWEEN_LEVEL.location().toString();
        GraceFastTravelManager graces = GraceFastTravelManager.get(lb);
        for (String[] r : REGIONS) {
            int[] c = LandsBetweenBiomeSource.regionCenter(r[0]);
            if (c != null) {
                graces.registerGrace(new BlockPos(c[0], 90, c[1]), r[1], dim, true);
            }
        }
        int[] c = LandsBetweenBiomeSource.regionCenter("limgrave");
        int x = c != null ? c[0] : -500;
        int z = (c != null ? c[1] : 1200) + START_SOUTH;
        lb.getChunk(new BlockPos(x, 80, z));
        int y = Math.max(lb.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1, 70);
        BlockPos start = new BlockPos(x, y, z);
        player.teleportTo(lb, x + 0.5, y, z + 0.5, 180.0f, 0.0f);
        player.setRespawnPosition(ModWorldgen.LANDS_BETWEEN_LEVEL, start, 180.0f, true, false);
        data(player).putBoolean(TAG, true);
        player.sendSystemMessage(Component.translatable("message.eldenring_core.welcome").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        return true;
    }
}
