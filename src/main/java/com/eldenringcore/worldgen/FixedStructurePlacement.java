package com.eldenringcore.worldgen;

import com.eldenringcore.mixin.ChunkGeneratorStructureStateAccessor;
import com.eldenringcore.registry.ModWorldgen;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Places a structure set at fixed block positions instead of a random grid, so a structure
 * generates exactly once (or never, with an empty list). Only active in the Lands Between
 * dimension. Extends {@link RandomSpreadStructurePlacement} so that /locate and other
 * structure searches keep working: every grid cell maps to the nearest fixed chunk.
 *
 * <pre>
 * "placement": { "type": "eldenring_core:fixed", "positions": [[-620, 1480]], "salt": 0 }
 * </pre>
 */
public class FixedStructurePlacement extends RandomSpreadStructurePlacement {

    public static final Codec<FixedStructurePlacement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.listOf().listOf().fieldOf("positions").forGetter(p -> p.positions),
            Codec.INT.optionalFieldOf("salt", 0).forGetter(FixedStructurePlacement::salt),
            Codec.INT.optionalFieldOf("exclusion_chunks", 7).forGetter(p -> p.exclusionChunks),
            Codec.BOOL.optionalFieldOf("any_dimension", false).forGetter(p -> p.anyDimension)
    ).apply(instance, FixedStructurePlacement::new));

    /** Ordinary structures may not start within this many chunks of a unique structure. */
    public static final int EXCLUSION_RADIUS_CHUNKS = 7;

    /** Fixed chunk -> exclusion radius in chunks (big landmarks keep ordinary structures further away). */
    private static final java.util.Map<Long, Integer> UNIQUE_CHUNKS = new ConcurrentHashMap<>();
    private static volatile Set<Long> nearUnique = Set.of();

    private final List<List<Integer>> positions;
    private final List<ChunkPos> chunks;
    private final int exclusionChunks;
    /** Also place outside the Lands Between (e.g. the End Hub in the End); the biome check still applies. */
    private final boolean anyDimension;

    public FixedStructurePlacement(List<List<Integer>> positions, int salt, int exclusionChunks, boolean anyDimension) {
        super(1, 0, RandomSpreadType.LINEAR, salt);
        this.positions = List.copyOf(positions);
        this.exclusionChunks = exclusionChunks;
        this.anyDimension = anyDimension;
        this.chunks = this.positions.stream()
                .filter(p -> p.size() >= 2)
                .map(p -> new ChunkPos(SectionPos.blockToSectionCoord(p.get(0)), SectionPos.blockToSectionCoord(p.get(1))))
                .toList();
        if (!this.chunks.isEmpty() && !anyDimension) {   // exclusion zones are a Lands Between thing
            this.chunks.forEach(c -> UNIQUE_CHUNKS.merge(c.toLong(), exclusionChunks, Math::max));
            rebuildExclusion();
        }
    }

    private static synchronized void rebuildExclusion() {
        Set<Long> near = new HashSet<>();
        for (var entry : UNIQUE_CHUNKS.entrySet()) {
            long packed = entry.getKey();
            int r = entry.getValue();
            int cx = ChunkPos.getX(packed);
            int cz = ChunkPos.getZ(packed);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz <= r * r) {
                        near.add(ChunkPos.asLong(cx + dx, cz + dz));
                    }
                }
            }
        }
        nearUnique = near;
    }

    /** The chunks this placement uses, packed as ChunkPos longs. */
    public java.util.Set<Long> chunkLongs() {
        java.util.Set<Long> out = new HashSet<>();
        for (ChunkPos c : this.chunks) {
            out.add(c.toLong());
        }
        return out;
    }

    /** True when an ordinary structure starting in this chunk would crowd a unique structure. */
    public static boolean isNearUnique(int chunkX, int chunkZ) {
        return nearUnique.contains(ChunkPos.asLong(chunkX, chunkZ));
    }

    @Override
    public ChunkPos getPotentialStructureChunk(long seed, int regionX, int regionZ) {
        ChunkPos best = null;
        long bestDist = Long.MAX_VALUE;
        for (ChunkPos chunk : this.chunks) {
            long dx = chunk.x - regionX;
            long dz = chunk.z - regionZ;
            long dist = dx * dx + dz * dz;
            if (dist < bestDist) {
                bestDist = dist;
                best = chunk;
            }
        }
        // No positions: a far but valid chunk (1,000,000 blocks out) that is never a placement chunk.
        return best != null ? best : new ChunkPos(62_500, 62_500);
    }

    @Override
    protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ) {
        if (!this.anyDimension
                && !(((ChunkGeneratorStructureStateAccessor) (Object) state).eldenring$getBiomeSource() instanceof LandsBetweenBiomeSource)) {
            return false;
        }
        for (ChunkPos chunk : this.chunks) {
            if (chunk.x == chunkX && chunk.z == chunkZ) {
                return true;
            }
        }
        return false;
    }

    @Override
    public StructurePlacementType<?> type() {
        return ModWorldgen.FIXED_PLACEMENT.get();
    }
}
