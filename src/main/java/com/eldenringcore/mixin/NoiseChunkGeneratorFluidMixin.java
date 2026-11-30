package com.eldenringcore.mixin;

import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import com.google.common.base.Suppliers;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * Mt. Gelmir's low ground is a lava sea (Nether style) instead of water: in the Lands Between the
 * global fluid picker returns lava up to {@link #GELMIR_LAVA_LEVEL} inside the Gelmir region.
 * Landmark terrain pads in Gelmir sit above this level (scripts/structure_plan.json "lava_level").
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseChunkGeneratorFluidMixin {
    private static final int GELMIR_LAVA_LEVEL = 90;

    @Shadow
    @Final
    @Mutable
    private Supplier<Aquifer.FluidPicker> globalFluidPicker;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void eldenring$gelmirLavaSea(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings, CallbackInfo ci) {
        if (!(biomeSource instanceof LandsBetweenBiomeSource)) {
            return;
        }
        Supplier<Aquifer.FluidPicker> base = this.globalFluidPicker;
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(GELMIR_LAVA_LEVEL, Blocks.LAVA.defaultBlockState());
        // Region per 16x16 column, cached: the picker is called for every aquifer cell.
        java.util.Map<Long, Boolean> gelmir = new java.util.concurrent.ConcurrentHashMap<>();
        this.globalFluidPicker = Suppliers.memoize(() -> {
            Aquifer.FluidPicker picker = base.get();
            return (x, y, z) -> {
                if (y < GELMIR_LAVA_LEVEL && y > -40 && gelmir.computeIfAbsent(((long) (x >> 4) << 32) ^ ((z >> 4) & 0xFFFFFFFFL),
                        k -> "gelmir".equals(LandsBetweenBiomeSource.regionAt((x & ~15) + 8, (z & ~15) + 8)))) {
                    return lava;
                }
                return picker.computeFluid(x, y, z);
            };
        });
    }
}
