package com.eldenringcore.mixin;

import com.eldenringcore.worldgen.FixedStructurePlacement;
import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps ordinary structures (any mod, any placement type) out of the area around the unique
 * structures placed by {@link FixedStructurePlacement}, so a ruin or a camp never cuts into a
 * boss arena. Lands Between only.
 */
@Mixin(StructurePlacement.class)
public abstract class StructurePlacementExclusionMixin {

    @Inject(method = "isStructureChunk", at = @At("HEAD"), cancellable = true)
    private void eldenring$keepClearOfUniqueStructures(ChunkGeneratorStructureState state, int chunkX, int chunkZ,
                                                       CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof FixedStructurePlacement) {
            return;
        }
        if (((ChunkGeneratorStructureStateAccessor) (Object) state).eldenring$getBiomeSource() instanceof LandsBetweenBiomeSource
                && FixedStructurePlacement.isNearUnique(chunkX, chunkZ)) {
            cir.setReturnValue(false);
        }
    }
}
