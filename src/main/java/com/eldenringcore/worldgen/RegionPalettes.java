package com.eldenringcore.worldgen;

import com.eldenringcore.EldenRingCore;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Re-colours mod structures to fit their region (e.g. Mt. Gelmir: stone bricks -> blackstone,
 * wood -> crimson). Palettes come from data/eldenring_core/region_palettes/<region>.json
 * ({"replace": {"minecraft:stone_bricks": "minecraft:polished_blackstone_bricks", ...}}), written by
 * scripts/gen_structure_worldgen.py; StructureStartPaletteMixin applies them as each structure
 * chunk is placed in the Lands Between. Block state properties (facing, half, waterlogged...) are kept.
 */
@Mod.EventBusSubscriber(modid = EldenRingCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RegionPalettes {
    private static volatile Map<String, Map<Block, Block>> palettes = Map.of();

    private RegionPalettes() {
    }

    public static Map<Block, Block> forRegion(String region) {
        return region == null ? null : palettes.get(region);
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent event) {
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), "region_palettes") {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
                Map<String, Map<Block, Block>> loaded = new HashMap<>();
                files.forEach((id, json) -> {
                    Map<Block, Block> map = new HashMap<>();
                    json.getAsJsonObject().getAsJsonObject("replace").entrySet().forEach(e -> {
                        Block from = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(e.getKey()));
                        Block to = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(e.getValue().getAsString()));
                        // Unknown ids resolve to air, so air is only accepted when written out on purpose (e.g. snow layers).
                        boolean toAir = "minecraft:air".equals(e.getValue().getAsString());
                        if (from != null && to != null && from != Blocks.AIR && (to != Blocks.AIR || toAir)) {
                            map.put(from, to);
                        }
                    });
                    loaded.put(id.getPath(), Map.copyOf(map));
                });
                palettes = Map.copyOf(loaded);
                EldenRingCore.LOGGER.info("Loaded structure palettes for {}", loaded.keySet());
            }
        });
    }

    /** Replaces palette blocks inside {@code area} (a structure piece clipped to the current chunk). */
    public static void apply(WorldGenLevel level, BoundingBox area, Map<Block, Block> palette) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = area.minX(); x <= area.maxX(); x++) {
            for (int z = area.minZ(); z <= area.maxZ(); z++) {
                for (int y = area.minY(); y <= area.maxY(); y++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    Block to = palette.get(state.getBlock());
                    if (to != null) {
                        level.setBlock(pos, copyProperties(state, to.defaultBlockState()), 2);
                    }
                }
            }
        }
    }

    private static BlockState copyProperties(BlockState from, BlockState to) {
        for (Property<?> p : from.getProperties()) {
            if (to.hasProperty(p)) {
                to = copy(from, to, p);
            }
        }
        return to;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> p) {
        return to.setValue(p, from.getValue(p));
    }
}
