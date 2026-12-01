package com.eldenringcore.mechanic;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModBlocks;
import com.eldenringcore.registry.ModWorldgen;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The boss arena next to each region's main landmark (data/eldenring_core/landmark_arenas/*.json,
 * written by scripts/gen_structure_worldgen.py). The terrain is already levelled there by a terrain
 * pad; the arena itself (floor, walls, Fog Gate, Site of Grace, boss controller) is built the first
 * time a player comes within {@link #BUILD_RADIUS} blocks, once per world.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LandmarkArenaManager {
    private static final int BUILD_RADIUS = 96;
    private static final int HALF = 14;

    record Arena(String id, String boss, int x, int z, Block floor, Block trim, boolean endPortal) {
    }

    private static volatile List<Arena> arenas = List.of();

    private LandmarkArenaManager() {
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent event) {
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), "landmark_arenas") {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
                List<Arena> loaded = new java.util.ArrayList<>();
                files.forEach((id, json) -> {
                    try {
                        JsonObject o = json.getAsJsonObject();
                        loaded.add(new Arena(id.toString(), o.get("boss").getAsString(),
                                o.get("x").getAsInt(), o.get("z").getAsInt(),
                                block(o.get("floor").getAsString(), Blocks.STONE_BRICKS),
                                block(o.get("trim").getAsString(), Blocks.POLISHED_DEEPSLATE),
                                o.has("end_portal") && o.get("end_portal").getAsBoolean()));
                    } catch (RuntimeException e) {
                        EldenRingCore.LOGGER.warn("Bad landmark arena {}: {}", id, e.toString());
                    }
                });
                arenas = List.copyOf(loaded);
                EldenRingCore.LOGGER.info("Loaded {} landmark boss arenas", loaded.size());
            }
        });
    }

    private static Block block(String id, Block fallback) {
        Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        return b == null || b == Blocks.AIR ? fallback : b;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || arenas.isEmpty() || event.getServer().getTickCount() % 40 != 0) {
            return;
        }
        ServerLevel level = event.getServer().getLevel(ModWorldgen.LANDS_BETWEEN_LEVEL);
        if (level == null || level.players().isEmpty()) {
            return;
        }
        Built built = Built.get(level);
        for (Arena arena : arenas) {
            if (built.ids.contains(arena.id())) {
                continue;
            }
            for (ServerPlayer player : level.players()) {
                double dx = player.getX() - arena.x();
                double dz = player.getZ() - arena.z();
                if (dx * dx + dz * dz <= BUILD_RADIUS * BUILD_RADIUS) {
                    build(level, arena);
                    built.ids.add(arena.id());
                    built.setDirty();
                    break;
                }
            }
        }
    }

    private static void build(ServerLevel level, Arena a) {
        int cx = a.x();
        int cz = a.z();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz) - 1;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState floor = a.floor().defaultBlockState();
        BlockState trim = a.trim().defaultBlockState();
        // Foundation, floor and a cleared space (trees, snow layers) above the arena.
        for (int dx = -HALF - 1; dx <= HALF + 1; dx++) {
            for (int dz = -HALF - 1; dz <= HALF + 1; dz++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(cx + dx, y + dy, cz + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                }
                level.setBlock(new BlockPos(cx + dx, y, cz + dz), floor, 2);
                for (int dy = 1; dy <= 14; dy++) {
                    level.setBlock(new BlockPos(cx + dx, y + dy, cz + dz), air, 2);
                }
            }
        }
        // Low walls with corner pillars; the north side is the Fog Gate entrance.
        for (int i = -HALF; i <= HALF; i++) {
            for (int[] p : new int[][]{{i, HALF}, {-HALF, i}, {HALF, i}, {i, -HALF}}) {
                if (p[1] == -HALF && Math.abs(i) <= 3) {
                    continue;
                }
                level.setBlock(new BlockPos(cx + p[0], y + 1, cz + p[1]), trim, 2);
            }
        }
        for (int[] c : new int[][]{{-HALF, -HALF}, {HALF, -HALF}, {-HALF, HALF}, {HALF, HALF}}) {
            for (int dy = 1; dy <= 6; dy++) {
                level.setBlock(new BlockPos(cx + c[0], y + dy, cz + c[1]), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 2);
            }
            level.setBlock(new BlockPos(cx + c[0], y + 7, cz + c[1]), Blocks.SOUL_LANTERN.defaultBlockState(), 2);
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = 1; dy <= 6; dy++) {
                boolean frame = Math.abs(dx) == 3 || dy == 6;
                level.setBlock(new BlockPos(cx + dx, y + dy, cz - HALF),
                        frame ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : ModBlocks.FOG_GATE.get().defaultBlockState(), 2);
            }
        }
        BlockPos grace = new BlockPos(cx, y + 1, cz - HALF - 3);
        level.setBlock(grace.below(), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        level.setBlock(grace, ModBlocks.SITE_OF_GRACE.get().defaultBlockState(), 3);
        BlockPos controller = new BlockPos(cx, y, cz);
        level.setBlock(controller, ModBlocks.BOSS_ARENA_CONTROLLER.get().defaultBlockState(), 3);
        if (level.getBlockEntity(controller) instanceof BossArenaBlockEntity be) {
            be.setBossId(a.boss());
        }
        if (a.endPortal()) {
            buildEndPortal(level, cx, y + 1, cz + 8);
        }
        GraceFastTravelManager.get(level).registerGrace(grace, "grace.eldenring_core.arena." + a.boss().substring(a.boss().indexOf(':') + 1));
        EldenRingCore.LOGGER.info("Built landmark arena {} ({}) at {} {} {}", a.id(), a.boss(), cx, y, cz);
    }

    /**
     * The way to the End, like DawnCraft: a vanilla-shaped ring of 12 End Remastered "ancient portal
     * frames" (endrem:ancient_portal_frame) facing inwards. Each frame takes one of the special eyes,
     * which the quest book gives for the region bosses; the 12th eye lights the portal.
     * Skipped when End Remastered is not installed.
     */
    private static void buildEndPortal(ServerLevel level, int px, int y, int pz) {
        Block frame = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("endrem", "ancient_portal_frame"));
        if (frame == null || frame == Blocks.AIR) {
            return;
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(new BlockPos(px + dx, y - 1, pz + dz), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 2);
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                boolean ring = (Math.abs(dx) == 2 || Math.abs(dz) == 2) && !corner;
                if (!ring) {
                    continue;
                }
                net.minecraft.core.Direction facing = dz == -2 ? net.minecraft.core.Direction.SOUTH
                        : dz == 2 ? net.minecraft.core.Direction.NORTH
                        : dx == -2 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST;
                BlockState state = frame.defaultBlockState();
                for (net.minecraft.world.level.block.state.properties.Property<?> prop : state.getProperties()) {
                    if (prop.getName().equals("facing") && prop instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dir
                            && dir.getPossibleValues().contains(facing)) {
                        state = state.setValue(dir, facing);
                    }
                }
                level.setBlock(new BlockPos(px + dx, y, pz + dz), state, 3);
            }
        }
        EldenRingCore.LOGGER.info("Built End portal ring (End Remastered) at {} {} {}", px, y, pz);
    }

    /** Which arenas this world has already built. */
    static final class Built extends SavedData {
        final Set<String> ids = new HashSet<>();

        static Built get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(Built::load, Built::new, EldenRingCore.MOD_ID + "_landmark_arenas");
        }

        static Built load(CompoundTag tag) {
            Built b = new Built();
            tag.getList("built", Tag.TAG_STRING).forEach(t -> b.ids.add(t.getAsString()));
            return b;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            this.ids.forEach(id -> list.add(StringTag.valueOf(id)));
            tag.put("built", list);
            return tag;
        }
    }
}
