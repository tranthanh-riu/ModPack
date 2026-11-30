package com.eldenringcore.mixin;

import com.eldenringcore.registry.ModWorldgen;
import com.eldenringcore.worldgen.LandsBetweenBiomeSource;
import com.eldenringcore.worldgen.RegionPalettes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/** After a structure is placed in a chunk of the Lands Between, re-colour it with its region palette. */
@Mixin(StructureStart.class)
public abstract class StructureStartPaletteMixin {

    @Shadow
    public abstract List<StructurePiece> getPieces();

    @Shadow
    public abstract BoundingBox getBoundingBox();

    @Inject(method = "placeInChunk", at = @At("TAIL"))
    private void eldenring$regionPalette(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                         RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, CallbackInfo ci) {
        if (!(generator.getBiomeSource() instanceof LandsBetweenBiomeSource)
                || level.getLevel().dimension() != ModWorldgen.LANDS_BETWEEN_LEVEL) {
            return;
        }
        BlockPos c = this.getBoundingBox().getCenter();
        Map<Block, Block> palette = RegionPalettes.forRegion(LandsBetweenBiomeSource.regionAt(c.getX(), c.getZ()));
        if (palette == null || palette.isEmpty()) {
            return;
        }
        for (StructurePiece piece : this.getPieces()) {
            BoundingBox b = piece.getBoundingBox();
            if (!b.intersects(chunkBox)) {
                continue;
            }
            BoundingBox clip = new BoundingBox(
                    Math.max(b.minX(), chunkBox.minX()), Math.max(b.minY(), chunkBox.minY()), Math.max(b.minZ(), chunkBox.minZ()),
                    Math.min(b.maxX(), chunkBox.maxX()), Math.min(b.maxY(), chunkBox.maxY()), Math.min(b.maxZ(), chunkBox.maxZ()));
            RegionPalettes.apply(level, clip, palette);
        }
    }
}
