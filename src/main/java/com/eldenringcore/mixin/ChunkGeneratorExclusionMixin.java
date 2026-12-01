package com.eldenringcore.mixin;

import com.eldenringcore.worldgen.FixedStructurePlacement;
import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Second line of {@link StructurePlacementExclusionMixin}: some mods (Valhelsia Structures) override
 * {@code isStructureChunk} without calling the base method, so their structures slipped into
 * landmark areas. This stops any non-fixed structure from starting near a unique one, whatever its placement.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorExclusionMixin {

    /** Structure -> the chunks its fixed placements use, per registry access (one per server). A structure
     * that also roams (random spread set) may only start near a unique build at its own fixed chunk. */
    @Unique
    private static volatile java.util.Map<Structure, java.util.Set<Long>> eldenring$fixedStructures;
    @Unique
    private static volatile RegistryAccess eldenring$fixedFor;

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void eldenring$keepClearOfUniqueStructures(StructureSet.StructureSelectionEntry entry, StructureManager structures,
                                                       RegistryAccess registries, RandomState random,
                                                       StructureTemplateManager templates, long seed, ChunkAccess chunk,
                                                       ChunkPos pos, SectionPos section, CallbackInfoReturnable<Boolean> cir) {
        if (!(((ChunkGenerator) (Object) this).getBiomeSource() instanceof LandsBetweenBiomeSource)
                || !FixedStructurePlacement.isNearUnique(pos.x, pos.z)) {
            return;
        }
        java.util.Set<Long> own = eldenring$fixed(registries).get(entry.structure().value());
        if (own == null || !own.contains(pos.toLong())) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private static java.util.Map<Structure, java.util.Set<Long>> eldenring$fixed(RegistryAccess registries) {
        java.util.Map<Structure, java.util.Set<Long>> map = eldenring$fixedStructures;
        if (map == null || eldenring$fixedFor != registries) {
            map = new IdentityHashMap<>();
            for (StructureSet s : registries.registryOrThrow(Registries.STRUCTURE_SET)) {
                if (s.placement() instanceof FixedStructurePlacement fixed) {
                    for (StructureSet.StructureSelectionEntry e : s.structures()) {
                        map.computeIfAbsent(e.structure().value(), k -> new java.util.HashSet<>()).addAll(fixed.chunkLongs());
                    }
                }
            }
            eldenring$fixedStructures = map;
            eldenring$fixedFor = registries;
        }
        return map;
    }
}
