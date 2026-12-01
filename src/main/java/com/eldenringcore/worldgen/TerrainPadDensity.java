package com.eldenringcore.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wraps the terrain's density and levels the ground around each landmark so the structure sits on
 * natural-looking land instead of a carved disc:
 * <ul>
 *   <li>The level is the terrain's own surface at the landmark (2nd highest of 5 samples), never lower
 *       than {@code y} (keeps landmarks out of the sea). No mesas or pits at a fixed height.</li>
 *   <li>The outline is irregular: the radius wobbles with the angle, then eases back into the
 *       original terrain over {@code blend} blocks.</li>
 * </ul>
 * {@code threshold}/{@code lift} let the same pads wrap {@code initial_density_without_jaggedness}
 * (surface where density crosses ~0.39) so aquifers see the levelled ground too.
 *
 * <pre>
 * { "type": "eldenring_core:terrain_pads", "base": "...final_density",
 *   "pads": [ { "x": -620, "z": 1480, "y": 66, "radius": 40, "blend": 64 } ] }
 * </pre>
 */
public record TerrainPadDensity(DensityFunction base, List<Pad> pads, double threshold, int lift) implements DensityFunction {

    /**
     * @param y     lowest allowed level (sea level guard)
     * @param depth 0 = the whole column below the level is solid; otherwise the pad only reaches
     *              this many blocks below it and the original terrain (caves) stays deeper down.
     */
    public record Pad(int x, int z, int y, int radius, int blend, int depth, int maxY) {
        public static final Codec<Pad> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Pad::x),
                Codec.INT.fieldOf("z").forGetter(Pad::z),
                Codec.INT.fieldOf("y").forGetter(Pad::y),
                Codec.INT.fieldOf("radius").forGetter(Pad::radius),
                Codec.INT.optionalFieldOf("blend", 64).forGetter(Pad::blend),
                Codec.INT.optionalFieldOf("depth", 0).forGetter(Pad::depth),
                // highest allowed level (structures that refuse high ground, e.g. Nightfall's Gate of Disaster)
                Codec.INT.optionalFieldOf("max_y", Integer.MAX_VALUE).forGetter(Pad::maxY)
        ).apply(i, Pad::new));

        /** Largest distance the pad can affect (radius can wobble up to +30%). */
        int reach() {
            return (int) Math.ceil(this.radius * 1.3) + this.blend;
        }

        /** Radius in the direction of (dx, dz): two sine waves with a per-pad phase. */
        double radiusAt(double dx, double dz) {
            double a = Math.atan2(dz, dx);
            int h = this.x * 73_856_093 ^ this.z * 19_349_663;
            double p1 = (h & 0xFFFF) / 65535.0 * Mth.TWO_PI;
            double p2 = ((h >>> 16) & 0xFFFF) / 65535.0 * Mth.TWO_PI;
            return this.radius * (1.0 + 0.18 * Math.sin(3 * a + p1) + 0.10 * Math.sin(5 * a + p2));
        }

        double vertical(int blockY, int level) {
            if (this.depth <= 0) {
                return 1.0;
            }
            return Mth.clamp((blockY - (level - this.depth) + 8) / 8.0, 0.0, 1.0);
        }
    }

    public static final Codec<TerrainPadDensity> CODEC = RecordCodecBuilder.create(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("base").forGetter(TerrainPadDensity::base),
            Pad.CODEC.listOf().fieldOf("pads").forGetter(TerrainPadDensity::pads),
            Codec.DOUBLE.optionalFieldOf("threshold", 0.0).forGetter(TerrainPadDensity::threshold),
            Codec.INT.optionalFieldOf("lift", 0).forGetter(TerrainPadDensity::lift)
    ).apply(i, TerrainPadDensity::new));

    public static final KeyDispatchDataCodec<TerrainPadDensity> KEY_CODEC = KeyDispatchDataCodec.of(CODEC);

    /** Density per block of height difference: solid below the level, air above it. */
    private static final double SLOPE = 0.08;
    private static final int SCAN_TOP = 300;
    private static final int SCAN_BOTTOM = -40;

    private static final Map<List<Pad>, Map<Long, List<Pad>>> INDEX_CACHE = new ConcurrentHashMap<>();
    /** Natural surface level per pad. Keyed by pad + threshold; only the Lands Between uses pads. */
    private static final Map<String, Integer> LEVEL_CACHE = new ConcurrentHashMap<>();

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

    /** The level of a pad: median natural surface around its centre, at least {@code pad.y}. */
    private int level(Pad pad) {
        String k = pad + "|" + this.threshold;
        Integer cached = LEVEL_CACHE.get(k);
        if (cached != null) {
            return cached;
        }
        int r = Math.max(8, pad.radius() / 2);
        int[] samples = {
                surfaceAt(pad.x(), pad.z()), surfaceAt(pad.x() + r, pad.z()), surfaceAt(pad.x() - r, pad.z()),
                surfaceAt(pad.x(), pad.z() + r), surfaceAt(pad.x(), pad.z() - r)};
        Arrays.sort(samples);
        // Upper-middle sample (2nd highest of 5): the landmark sits on the ground, not in a hollow.
        int level = Math.min(pad.maxY(), Math.max(pad.y(), samples[3]));
        LEVEL_CACHE.put(k, level);
        return level;
    }

    /** Highest Y whose original density is above the threshold (scan in steps of 4, then refine). */
    private int surfaceAt(int x, int z) {
        for (int y = SCAN_TOP; y >= SCAN_BOTTOM; y -= 4) {
            if (this.base.compute(new DensityFunction.SinglePointContext(x, y, z)) > this.threshold) {
                for (int yy = y + 3; yy > y; yy--) {
                    if (this.base.compute(new DensityFunction.SinglePointContext(x, yy, z)) > this.threshold) {
                        return yy;
                    }
                }
                return y;
            }
        }
        return SCAN_BOTTOM;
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
        int strongestLevel = 0;
        for (Pad p : near) {
            double dx = (double) ctx.blockX() - p.x();
            double dz = (double) ctx.blockZ() - p.z();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist >= p.reach()) {
                continue;
            }
            double r = p.radiusAt(dx, dz);
            double w = dist <= r ? 1.0 : (dist >= r + p.blend() ? 0.0 : Mth.smoothstep(1.0 - (dist - r) / p.blend()));
            if (w <= 0.0) {
                continue;
            }
            int lvl = level(p);
            w *= p.vertical(ctx.blockY(), lvl);
            if (w > weight) {
                weight = w;
                strongest = p;
                strongestLevel = lvl;
            }
        }
        if (strongest == null) {
            return original;
        }
        double plateau = (strongestLevel + this.lift - ctx.blockY()) * SLOPE;
        return Mth.lerp(weight, original, plateau);
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new TerrainPadDensity(this.base.mapAll(visitor), this.pads, this.threshold, this.lift));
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
