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

    /** Structures placed by {@link FixedStructurePlacement}, per registry access (one per server). */
    @Unique
    private static volatile Set<Structure> eldenring$fixedStructures;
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
        if (!eldenring$fixed(registries).contains(entry.structure().value())) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private static Set<Structure> eldenring$fixed(RegistryAccess registries) {
        Set<Structure> set = eldenring$fixedStructures;
        if (set == null || eldenring$fixedFor != registries) {
            set = Collections.newSetFromMap(new IdentityHashMap<>());
            for (StructureSet s : registries.registryOrThrow(Registries.STRUCTURE_SET)) {
                if (s.placement() instanceof FixedStructurePlacement) {
                    for (StructureSet.StructureSelectionEntry e : s.structures()) {
                        set.add(e.structure().value());
                    }
                }
            }
            eldenring$fixedStructures = set;
            eldenring$fixedFor = registries;
        }
        return set;
    }
}
