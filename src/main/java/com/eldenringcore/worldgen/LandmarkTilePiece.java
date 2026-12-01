package com.eldenringcore.worldgen;

import com.eldenringcore.EldenRingCore;
import com.eldenringcore.registry.ModWorldgen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.io.InputStream;
import java.util.Optional;

/**
 * One 16x16 column of a {@link LandmarkStructure}. On placement it clears the terrain/trees inside
 * the build's volume above its foundation, then reads its tile (gzip NBT: palette, packed positions,
 * state indices) from the datapack and sets the blocks. Nothing is cached between chunks.
 */
public class LandmarkTilePiece extends StructurePiece {
    private final String landmark;
    private final int tx;
    private final int tz;
    private final BlockPos origin;

    public LandmarkTilePiece(String landmark, BlockPos origin, int tx, int tz, int height) {
        super(ModWorldgen.LANDMARK_PIECE.get(), 0, new BoundingBox(
                origin.getX() + tx * 16, origin.getY(), origin.getZ() + tz * 16,
                origin.getX() + tx * 16 + 15, origin.getY() + height - 1, origin.getZ() + tz * 16 + 15));
        this.landmark = landmark;
        this.tx = tx;
        this.tz = tz;
        this.origin = origin;
    }

    public LandmarkTilePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModWorldgen.LANDMARK_PIECE.get(), tag);
        this.landmark = tag.getString("Landmark");
        this.tx = tag.getInt("TX");
        this.tz = tag.getInt("TZ");
        this.origin = new BlockPos(tag.getInt("OX"), tag.getInt("OY"), tag.getInt("OZ"));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putString("Landmark", this.landmark);
        tag.putInt("TX", this.tx);
        tag.putInt("TZ", this.tz);
        tag.putInt("OX", this.origin.getX());
        tag.putInt("OY", this.origin.getY());
        tag.putInt("OZ", this.origin.getZ());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        CompoundTag tile = readTile();
        if (tile == null) {
            return;
        }
        int ground = LandmarkStructure.index(this.landmark).map(LandmarkStructure.Index::ground).orElse(0);
        int bx = this.origin.getX() + this.tx * 16;
        int bz = this.origin.getZ() + this.tz * 16;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // Clear terrain, trees and snow inside the build's volume above its foundation.
        for (int x = Math.max(bx, chunkBox.minX()); x <= Math.min(bx + 15, chunkBox.maxX()); x++) {
            for (int z = Math.max(bz, chunkBox.minZ()); z <= Math.min(bz + 15, chunkBox.maxZ()); z++) {
                for (int y = this.origin.getY() + ground; y <= this.boundingBox.maxY(); y++) {
                    p.set(x, y, z);
                    if (!level.getBlockState(p).isAir()) {
                        level.setBlock(p, air, 2);
                    }
                }
            }
        }
        HolderGetter<Block> blocks = level.holderLookup(Registries.BLOCK);
        ListTag paletteTag = tile.getList("palette", Tag.TAG_COMPOUND);
        BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompound(i));
        }
        int[] pos = tile.getIntArray("pos");
        int[] state = tile.getIntArray("state");
        for (int i = 0; i < pos.length; i++) {
            int v = pos[i];
            p.set(bx + (v & 15), this.origin.getY() + (v >>> 8), bz + ((v >>> 4) & 15));
            if (chunkBox.isInside(p)) {
                level.setBlock(p, palette[state[i]], 2);
            }
        }
        // The few chests scripts/landmark_tiles.py kept get a loot table (Lootr then makes them per player).
        for (LandmarkStructure.Loot loot : LandmarkStructure.index(this.landmark).map(LandmarkStructure.Index::loot).orElse(java.util.List.of())) {
            p.set(this.origin.getX() + loot.x(), this.origin.getY() + loot.y(), this.origin.getZ() + loot.z());
            if (chunkBox.isInside(p) && level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(loot.table(), random.nextLong());
            }
        }
    }

    private CompoundTag readTile() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return null;
        }
        ResourceLocation loc = new ResourceLocation(EldenRingCore.MOD_ID,
                "landmark_tiles/" + this.landmark + "/" + this.tx + "_" + this.tz + ".nbt");
        Optional<Resource> res = server.getResourceManager().getResource(loc);
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream in = res.get().open()) {
            return NbtIo.readCompressed(in);
        } catch (Exception e) {
            EldenRingCore.LOGGER.error("Bad landmark tile {}", loc, e);
            return null;
        }
    }
}
