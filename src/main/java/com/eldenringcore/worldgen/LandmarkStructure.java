package com.eldenringcore.worldgen;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModWorldgen;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A big hand-built landmark (castle, cathedral...) made from a schematic cut into 16x16 chunk tiles
 * by scripts/landmark_tiles.py (data/eldenring_core/landmark_tiles/&lt;id&gt;/). It is centred on the
 * placement chunk, never rotated, and sunk by its foundation depth ("ground") into the terrain pad.
 * Each chunk loads only its own tile while generating (LandmarkTilePiece), so huge builds stay light.
 *
 * <pre>{ "type": "eldenring_core:landmark", "landmark": "mega_castle", "biomes": "...", "step": "surface_structures",
 *   "spawn_overrides": {}, "terrain_adaptation": "none", "y": 120 (optional absolute base), "lift": 80 (optional) }</pre>
 */
public class LandmarkStructure extends Structure {
    public static final Codec<LandmarkStructure> CODEC = RecordCodecBuilder.create(i -> i.group(
            settingsCodec(i),
            Codec.STRING.fieldOf("landmark").forGetter(s -> s.landmark),
            Codec.INT.optionalFieldOf("y").forGetter(s -> s.fixedY),
            Codec.INT.optionalFieldOf("lift", 0).forGetter(s -> s.lift)
    ).apply(i, LandmarkStructure::new));

    /** Size, foundation depth and tile list of a landmark, from its index.json. */
    public record Index(int sx, int sy, int sz, int ground, java.util.Set<Long> tiles, java.util.List<Loot> loot,
                        int[] access, int[] bossSpot, String boss, java.util.List<int[]> spawners) {
    }

    /** A kept loot chest/barrel, in landmark coordinates (index.json "loot": [[x, y, z, table], ...]). */
    public record Loot(int x, int y, int z, ResourceLocation table) {
    }

    private static final Map<String, Optional<Index>> INDEX = new ConcurrentHashMap<>();

    private final String landmark;
    /** Absolute Y of the build's bottom (floating islands over the sea); empty = follow the ground. */
    private final Optional<Integer> fixedY;
    /** Extra blocks above the ground (floating builds over land). */
    private final int lift;

    public LandmarkStructure(StructureSettings settings, String landmark, Optional<Integer> fixedY, int lift) {
        super(settings);
        this.landmark = landmark;
        this.fixedY = fixedY;
        this.lift = lift;
    }

    public static Optional<Index> index(String landmark) {
        return INDEX.computeIfAbsent(landmark, LandmarkStructure::loadIndex);
    }

    private static Optional<Index> loadIndex(String landmark) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return Optional.empty();
        }
        ResourceLocation loc = new ResourceLocation(EldenRingCore.MOD_ID, "landmark_tiles/" + landmark + "/index.json");
        Optional<Resource> res = server.getResourceManager().getResource(loc);
        if (res.isEmpty()) {
            EldenRingCore.LOGGER.warn("Landmark {} has no {}", landmark, loc);
            return Optional.empty();
        }
        try (Reader r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            JsonArray size = o.getAsJsonArray("size");
            java.util.Set<Long> tiles = new java.util.HashSet<>();
            o.getAsJsonArray("tiles").forEach(t -> tiles.add(ChunkPos.asLong(t.getAsJsonArray().get(0).getAsInt(), t.getAsJsonArray().get(1).getAsInt())));
            java.util.List<Loot> loot = new java.util.ArrayList<>();
            if (o.has("loot")) {
                o.getAsJsonArray("loot").forEach(e -> {
                    JsonArray a = e.getAsJsonArray();
                    loot.add(new Loot(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(),
                            new ResourceLocation(a.get(3).getAsString())));
                });
            }
            int[] access = null;   // [stairX, stairZ, topY, edgeX, edgeZ] from scripts/landmark_tiles.py
            if (o.has("access") && o.get("access").isJsonArray()) {
                JsonArray a = o.getAsJsonArray("access");
                access = new int[a.size()];
                for (int k = 0; k < access.length; k++) {
                    access[k] = a.get(k).getAsInt();
                }
            }
            int[] bossSpot = null;   // "boss": [x, y, z, entity id] - side boss arena inside the build
            String boss = null;
            if (o.has("boss") && o.get("boss").isJsonArray()) {
                JsonArray b = o.getAsJsonArray("boss");
                bossSpot = new int[]{b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt()};
                boss = b.get(3).getAsString();
            }
            java.util.List<int[]> spawners = new java.util.ArrayList<>();   // "guards": [[x, y, z], ...]
            if (o.has("guards") && o.get("guards").isJsonArray()) {
                o.getAsJsonArray("guards").forEach(e -> {
                    JsonArray g = e.getAsJsonArray();
                    spawners.add(new int[]{g.get(0).getAsInt(), g.get(1).getAsInt(), g.get(2).getAsInt()});
                });
            }
            return Optional.of(new Index(size.get(0).getAsInt(), size.get(1).getAsInt(), size.get(2).getAsInt(),
                    o.get("ground").getAsInt(), tiles, java.util.List.copyOf(loot), access, bossSpot, boss,
                    java.util.List.copyOf(spawners)));
        } catch (Exception e) {
            EldenRingCore.LOGGER.error("Bad landmark index {}", loc, e);
            return Optional.empty();
        }
    }

    /** Called on datapack reload so edited tiles are picked up. */
    public static void clearCache() {
        INDEX.clear();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        Optional<Index> idx = index(this.landmark);
        if (idx.isEmpty()) {
            return Optional.empty();
        }
        Index index = idx.get();
        ChunkPos chunk = ctx.chunkPos();
        // Chunk-aligned origin so every 16x16 tile is exactly one chunk; centred on the placement chunk.
        int ox = (chunk.getMiddleBlockX() - index.sx() / 2) & ~15;
        int oz = (chunk.getMiddleBlockZ() - index.sz() / 2) & ~15;
        int surface = ctx.chunkGenerator().getFirstOccupiedHeight(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(),
                Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        int oy = this.fixedY.orElse(surface - index.ground() + this.lift);
        BlockPos origin = new BlockPos(ox, oy, oz);
        // The stub position is where the biome check happens: use the build's centre, not its corner
        // (a 256-wide build's corner is ~180 blocks away and may sit in another biome).
        BlockPos centre = origin.offset(index.sx() / 2, 0, index.sz() / 2);
        return Optional.of(new GenerationStub(centre, builder -> {
            // The access stair's chunk needs a piece even when the schematic has no blocks there.
            java.util.Set<Long> pieces = new java.util.HashSet<>(index.tiles());
            if (index.access() != null) {
                pieces.add(ChunkPos.asLong(Math.floorDiv(index.access()[0], 16), Math.floorDiv(index.access()[1], 16)));
            }
            for (long t : pieces) {
                // Grounded builds fill the gap under them down to the terrain; floating ones (y / lift) stay in the air.
                builder.addPiece(new LandmarkTilePiece(this.landmark, origin, ChunkPos.getX(t), ChunkPos.getZ(t), index.sy(),
                        this.fixedY.isEmpty() && this.lift == 0));
            }
        }));
    }

    @Override
    public StructureType<?> type() {
        return ModWorldgen.LANDMARK_STRUCTURE.get();
    }
}
