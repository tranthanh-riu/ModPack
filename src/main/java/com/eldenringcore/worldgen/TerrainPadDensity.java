package com.eldenringcore.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wraps the terrain's final density and flattens the ground around each landmark: inside
 * {@code radius} of a pad the surface is a flat plateau at {@code y}, then over {@code blend}
 * blocks it eases back into the original terrain. Used by the Lands Between noise settings so the
 * land is shaped around the unique structures instead of the other way round.
 *
 * <pre>
 * { "type": "eldenring_core:terrain_pads", "base": "minecraft:overworld/noise_router/final_density",
 *   "pads": [ { "x": -620, "z": 1480, "y": 78, "radius": 40, "blend": 48 } ] }
 * </pre>
 */
public record TerrainPadDensity(DensityFunction base, List<Pad> pads) implements DensityFunction {

    /**
     * @param depth 0 = the whole column below the plateau is solid; otherwise the pad only reaches
     *              this many blocks below {@code y} and the original terrain (caves) stays deeper down.
     */
    public record Pad(int x, int z, int y, int radius, int blend, int depth) {
        public static final Codec<Pad> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Pad::x),
                Codec.INT.fieldOf("z").forGetter(Pad::z),
                Codec.INT.fieldOf("y").forGetter(Pad::y),
                Codec.INT.fieldOf("radius").forGetter(Pad::radius),
                Codec.INT.optionalFieldOf("blend", 48).forGetter(Pad::blend),
                Codec.INT.optionalFieldOf("depth", 0).forGetter(Pad::depth)
        ).apply(i, Pad::new));

        /** 1 at and above {@code y - depth}, fading to 0 over 8 blocks below it. */
        double vertical(int blockY) {
            if (this.depth <= 0) {
                return 1.0;
            }
            return Mth.clamp((blockY - (this.y - this.depth) + 8) / 8.0, 0.0, 1.0);
        }

        int reach() {
            return this.radius + this.blend;
        }
    }

    public static final Codec<TerrainPadDensity> CODEC = RecordCodecBuilder.create(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("base").forGetter(TerrainPadDensity::base),
            Pad.CODEC.listOf().fieldOf("pads").forGetter(TerrainPadDensity::pads)
    ).apply(i, TerrainPadDensity::new));

    public static final KeyDispatchDataCodec<TerrainPadDensity> KEY_CODEC = KeyDispatchDataCodec.of(CODEC);

    /** Density per block of height difference: solid below the pad surface, air above it. */
    private static final double SLOPE = 0.08;

    private static final Map<List<Pad>, Map<Long, List<Pad>>> INDEX_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Pads whose influence reaches each chunk, so a sample only tests the few pads nearby. */
    private Map<Long, List<Pad>> index() {
        return INDEX_CACHE.computeIfAbsent(this.pads, list -> {
            Map<Long, List<Pad>> map = new HashMap<>();
            for (Pad p : list) {
                int r = p.reach();
                for (int cx = (p.x() - r) >> 4; cx <= (p.x() + r) >> 4; cx++) {
                    for (int cz = (p.z() - r) >> 4; cz <= (p.z() + r) >> 4; cz++) {
                        map.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(p);
                    }
                }
            }
            return map;
        });
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    @Override
    public double compute(FunctionContext ctx) {
        double original = this.base.compute(ctx);
        List<Pad> near = index().get(key(ctx.blockX() >> 4, ctx.blockZ() >> 4));
        if (near == null) {
            return original;
        }
        double weight = 0.0;
        Pad strongest = null;
        for (Pad p : near) {
            double dist = Math.sqrt(Mth.square((double) ctx.blockX() - p.x()) + Mth.square((double) ctx.blockZ() - p.z()));
            if (dist >= p.reach()) {
                continue;
            }
            double w = (dist <= p.radius() ? 1.0 : Mth.smoothstep(1.0 - (dist - p.radius()) / p.blend()))
                    * p.vertical(ctx.blockY());
            if (w > weight) {
                weight = w;
                strongest = p;
            }
        }
        if (strongest == null) {
            return original;
        }
        double plateau = (strongest.y() - ctx.blockY()) * SLOPE;
        return Mth.lerp(weight, original, plateau);
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new TerrainPadDensity(this.base.mapAll(visitor), this.pads));
    }

    @Override
    public double minValue() {
        return Math.min(this.base.minValue(), -400 * SLOPE);
    }

    @Override
    public double maxValue() {
        return Math.max(this.base.maxValue(), 400 * SLOPE);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return KEY_CODEC;
    }
}
