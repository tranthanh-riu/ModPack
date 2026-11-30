package com.eldenringcore.registry;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.worldgen.FixedStructurePlacement;
import com.eldenringcore.worldgen.LandmarkStructure;
import com.eldenringcore.worldgen.LandmarkTilePiece;
import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import com.eldenringcore.worldgen.TerrainPadDensity;
import net.minecraft.world.level.levelgen.DensityFunction;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class ModWorldgen {
    public static final ResourceKey<Level> LANDS_BETWEEN_LEVEL = ResourceKey.create(
            Registries.DIMENSION,
            new ResourceLocation(EldenRingCore.MOD_ID, "lands_between")
    );

    /** Terrain seed of the Lands Between, identical in every world (see ChunkMapSeedMixin). */
    public static final long LANDS_BETWEEN_SEED = 0x456C64656E52696EL; // "EldenRin"

    public static final DeferredRegister<Codec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, EldenRingCore.MOD_ID);

    public static final RegistryObject<Codec<LandsBetweenBiomeSource>> LANDS_BETWEEN_BIOME_SOURCE =
            BIOME_SOURCES.register("lands_between", () -> LandsBetweenBiomeSource.CODEC);

    public static final DeferredRegister<StructurePlacementType<?>> STRUCTURE_PLACEMENTS =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, EldenRingCore.MOD_ID);

    public static final DeferredRegister<Codec<? extends DensityFunction>> DENSITY_FUNCTION_TYPES =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, EldenRingCore.MOD_ID);

    /** "eldenring_core:terrain_pads" - flat ground around the unique structures. */
    public static final RegistryObject<Codec<TerrainPadDensity>> TERRAIN_PADS =
            DENSITY_FUNCTION_TYPES.register("terrain_pads", () -> TerrainPadDensity.CODEC);

    /** "eldenring_core:fixed" - one structure per listed position, Lands Between only. */
    public static final RegistryObject<StructurePlacementType<FixedStructurePlacement>> FIXED_PLACEMENT =
            STRUCTURE_PLACEMENTS.register("fixed", () -> () -> FixedStructurePlacement.CODEC);

    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, EldenRingCore.MOD_ID);

    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, EldenRingCore.MOD_ID);

    /** "eldenring_core:landmark" - schematic landmark cut into chunk tiles (scripts/landmark_tiles.py). */
    public static final RegistryObject<StructureType<LandmarkStructure>> LANDMARK_STRUCTURE =
            STRUCTURE_TYPES.register("landmark", () -> () -> LandmarkStructure.CODEC);

    public static final RegistryObject<StructurePieceType> LANDMARK_PIECE =
            STRUCTURE_PIECES.register("landmark_tile", () -> LandmarkTilePiece::new);
}
