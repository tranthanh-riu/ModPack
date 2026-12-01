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
    /** Fill the space under the build down to the ground (false for floating builds). */
    private final boolean fillBelow;
    /** Deepest a foundation column goes, so a build at a cliff edge does not grow a pillar to bedrock. */
    private static final int MAX_FILL = 96;
    /** Columns whose lowest block is at most this many layers above the foundation count as the base. */
    private static final int FOUNDATION_BAND = 8;

    public LandmarkTilePiece(String landmark, BlockPos origin, int tx, int tz, int height, boolean fillBelow) {
        super(ModWorldgen.LANDMARK_PIECE.get(), 0, new BoundingBox(
                origin.getX() + tx * 16, origin.getY(), origin.getZ() + tz * 16,
                origin.getX() + tx * 16 + 15, origin.getY() + height - 1, origin.getZ() + tz * 16 + 15));
        this.landmark = landmark;
        this.tx = tx;
        this.tz = tz;
        this.origin = origin;
        this.fillBelow = fillBelow;
    }

    public LandmarkTilePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModWorldgen.LANDMARK_PIECE.get(), tag);
        this.landmark = tag.getString("Landmark");
        this.tx = tag.getInt("TX");
        this.tz = tag.getInt("TZ");
        this.origin = new BlockPos(tag.getInt("OX"), tag.getInt("OY"), tag.getInt("OZ"));
        this.fillBelow = !tag.contains("Fill") || tag.getBoolean("Fill");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putString("Landmark", this.landmark);
        tag.putInt("TX", this.tx);
        tag.putInt("TZ", this.tz);
        tag.putInt("OX", this.origin.getX());
        tag.putInt("OY", this.origin.getY());
        tag.putInt("OZ", this.origin.getZ());
        tag.putBoolean("Fill", this.fillBelow);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        LandmarkStructure.Index idx = LandmarkStructure.index(this.landmark).orElse(null);
        if (idx != null && idx.access() != null && Math.floorDiv(idx.access()[0], 16) == this.tx
                && Math.floorDiv(idx.access()[1], 16) == this.tz) {
            buildAccessStair(level, chunkBox, idx.access());
        }
        CompoundTag tile = readTile();
        if (tile == null) {
            return;
        }
        int ground = LandmarkStructure.index(this.landmark).map(LandmarkStructure.Index::ground).orElse(0);
        int bx = this.origin.getX() + this.tx * 16;
        int bz = this.origin.getZ() + this.tz * 16;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        HolderGetter<Block> blocks = level.holderLookup(Registries.BLOCK);
        ListTag paletteTag = tile.getList("palette", Tag.TAG_COMPOUND);
        BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompound(i));
        }
        int[] pos = tile.getIntArray("pos");
        int[] state = tile.getIntArray("state");
        int[] lowest = new int[256];                 // per column: index of the build's lowest block
        java.util.Arrays.fill(lowest, -1);
        for (int i = 0; i < pos.length; i++) {
            int col = pos[i] & 255;
            if (lowest[col] < 0 || (pos[i] >>> 8) < (pos[lowest[col]] >>> 8)) {
                lowest[col] = i;
            }
        }
        // Clear terrain, trees and snow only in the columns the build occupies, from its lowest block
        // (never under the foundation, never in empty columns): the land around and under overhangs
        // keeps its natural shape instead of being cut into a square pit.
        for (int col = 0; col < 256; col++) {
            if (lowest[col] < 0) {
                continue;
            }
            int x = bx + (col & 15);
            int z = bz + (col >>> 4);
            if (x < chunkBox.minX() || x > chunkBox.maxX() || z < chunkBox.minZ() || z > chunkBox.maxZ()) {
                continue;
            }
            int from = this.origin.getY() + Math.max(ground, pos[lowest[col]] >>> 8);
            for (int y = from; y <= this.boundingBox.maxY(); y++) {
                p.set(x, y, z);
                if (!level.getBlockState(p).isAir()) {
                    level.setBlock(p, air, 2);
                }
            }
        }
        for (int i = 0; i < pos.length; i++) {
            int v = pos[i];
            p.set(bx + (v & 15), this.origin.getY() + (v >>> 8), bz + ((v >>> 4) & 15));
            if (chunkBox.isInside(p)) {
                level.setBlock(p, palette[state[i]], 2);
            }
        }
        if (this.fillBelow) {
            fillFoundation(level, chunkBox, bx, bz, pos, state, palette, lowest, ground);
        }
        LandmarkStructure.Index index = LandmarkStructure.index(this.landmark).orElse(null);
        if (index != null) {
            placeBossArena(level, chunkBox, index);
            placeSpawners(level, chunkBox, index, random);
        }
        // The few chests scripts/landmark_tiles.py kept get a loot table (Lootr then makes them per player).
        for (LandmarkStructure.Loot loot : LandmarkStructure.index(this.landmark).map(LandmarkStructure.Index::loot).orElse(java.util.List.of())) {
            p.set(this.origin.getX() + loot.x(), this.origin.getY() + loot.y(), this.origin.getZ() + loot.z());
            if (chunkBox.isInside(p) && level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(loot.table(), random.nextLong());
            }
        }
    }

    /**
     * Schematics are cut out of their own world, so their underside rarely meets our terrain: a hill
     * under one wing, an overhang or a lava sea under another. Each column of the build is extended
     * down from its lowest block until it reaches solid ground (through air, water, lava, leaves and
     * snow), with dirt under grass/dirt and stone under anything else.
     */
    private void fillFoundation(WorldGenLevel level, BoundingBox chunkBox, int bx, int bz, int[] pos, int[] state,
                                BlockState[] palette, int[] lowest, int ground) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int col = 0; col < 256; col++) {
            int i = lowest[col];
            if (i < 0) {
                continue;
            }
            int x = bx + (col & 15);
            int z = bz + (col >>> 4);
            int bottom = this.origin.getY() + (pos[i] >>> 8);
            if (x < chunkBox.minX() || x > chunkBox.maxX() || z < chunkBox.minZ() || z > chunkBox.maxZ()) {
                continue;
            }
            BlockState top = palette[state[i]];
            // Only the build's base: high overhangs (eaves, balconies, bridges) and thin blocks (lanterns,
            // water, chains) are left open, or they would become walls down to the ground.
            if ((pos[i] >>> 8) > ground + FOUNDATION_BAND || !top.canOcclude()) {
                continue;
            }
            BlockState fill = top.is(net.minecraft.tags.BlockTags.DIRT) || top.is(Blocks.GRASS_BLOCK) ? dirt : stone;
            for (int y = bottom - 1; y > bottom - 1 - MAX_FILL && y > level.getMinBuildHeight(); y--) {
                p.set(x, y, z);
                BlockState here = level.getBlockState(p);
                boolean open = here.isAir() || here.canBeReplaced() || !here.getFluidState().isEmpty()
                        || here.is(net.minecraft.tags.BlockTags.LEAVES) || here.is(net.minecraft.tags.BlockTags.LOGS);
                if (!open) {
                    break;
                }
                level.setBlock(p, fill, 2);
            }
        }
    }

    /** The side boss of the build: an arena controller in the floor of its roomiest hall (spawns on approach). */
    private void placeBossArena(WorldGenLevel level, BoundingBox chunkBox, LandmarkStructure.Index index) {
        if (index.bossSpot() == null || index.boss() == null) {
            return;
        }
        int[] b = index.bossSpot();
        BlockPos pos = new BlockPos(this.origin.getX() + b[0], this.origin.getY() + b[1] - 1, this.origin.getZ() + b[2]);
        if (!chunkBox.isInside(pos)) {
            return;
        }
        level.setBlock(pos, com.eldenringcore.registry.ModBlocks.BOSS_ARENA_CONTROLLER.get().defaultBlockState(), 2);
        if (level.getBlockEntity(pos) instanceof com.eldenringcore.mechanic.BossArenaBlockEntity arena) {
            arena.setBossId(index.boss());
        }
    }

    private static final java.util.Set<String> NO_SPAWNER = java.util.Set.of(
            "minecraft:creeper", "minecraft:enderman");   // they would blow up / dismantle the build

    /**
     * Guards in the roofed rooms: one persistent monster per spot, of the biome it stands in (weighted
     * like natural spawning, mod additions included), placed once when the build generates.
     */
    private void placeSpawners(WorldGenLevel level, BoundingBox chunkBox, LandmarkStructure.Index index, RandomSource random) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int[] s : index.spawners()) {
            p.set(this.origin.getX() + s[0], this.origin.getY() + s[1], this.origin.getZ() + s[2]);
            if (!chunkBox.isInside(p)) {
                continue;
            }
            java.util.List<net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData> mobs = new java.util.ArrayList<>();
            boolean end = level.getBiome(p).is(net.minecraft.tags.BiomeTags.IS_END);   // End Hub: endermen are the End's mob
            for (var d : level.getBiome(p).value().getMobSettings()
                    .getMobs(net.minecraft.world.entity.MobCategory.MONSTER).unwrap()) {
                String id = String.valueOf(net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(d.type));
                if (!NO_SPAWNER.contains(id) || (end && id.equals("minecraft:enderman"))) {
                    mobs.add(d);
                }
            }
            if (mobs.isEmpty()) {
                continue;
            }
            int total = mobs.stream().mapToInt(d -> d.getWeight().asInt()).sum();
            int roll = random.nextInt(Math.max(1, total));
            net.minecraft.world.entity.EntityType<?> type = mobs.get(0).type;
            for (var d : mobs) {
                roll -= d.getWeight().asInt();
                if (roll < 0) {
                    type = d.type;
                    break;
                }
            }
            // One guard per spot, placed once: clear them out and the build stays clear (natural spawning goes on as usual).
            net.minecraft.world.entity.Entity e = type.create(level.getLevel());
            if (e instanceof net.minecraft.world.entity.Mob mob) {
                mob.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(p), net.minecraft.world.entity.MobSpawnType.STRUCTURE, null, null);
                mob.setPersistenceRequired();
                level.addFreshEntityWithPassengers(mob);
            }
        }
    }

    /** Ring around the stair pillar, walked clockwise; each step is one block higher. */
    private static final int[][] RING = {{-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}};

    /**
     * Builds that end up high above the terrain (floating islands, builds on their own rock) get a
     * spiral stone stair from the ground up to an edge of their main level, plus a short bridge onto it.
     * The spot comes from scripts/landmark_tiles.py ("access"); the 5x5 stair lies inside one chunk.
     */
    private void buildAccessStair(WorldGenLevel level, BoundingBox chunkBox, int[] a) {
        int cx = this.origin.getX() + a[0];
        int cz = this.origin.getZ() + a[1];
        int top = this.origin.getY() + a[2];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int ground = top - 1;
        while (ground > level.getMinBuildHeight()) {
            p.set(cx, ground, cz);
            BlockState here = level.getBlockState(p);
            if (!(here.isAir() || here.canBeReplaced() || !here.getFluidState().isEmpty()
                    || here.is(net.minecraft.tags.BlockTags.LEAVES))) {
                break;
            }
            ground--;
        }
        if (top - ground <= 6) {
            return;   // the build sits on the ground here: no stair needed
        }
        BlockState pillar = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = ground + 1; y < top; y++) {
            set(level, chunkBox, p.set(cx, y, cz), pillar);
            int[] c = RING[(y - ground - 1) % RING.length];
            int[] n = RING[(y - ground) % RING.length];
            net.minecraft.core.Direction facing = net.minecraft.core.Direction.fromDelta(n[0] - c[0], 0, n[1] - c[1]);
            BlockState step = Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.StairBlock.FACING,
                            facing != null ? facing : net.minecraft.core.Direction.NORTH);
            set(level, chunkBox, p.set(cx + c[0], y, cz + c[1]), step);
            for (int h = 1; h <= 3; h++) {   // headroom (terrain near the bottom)
                p.set(cx + c[0], y + h, cz + c[1]);
                if (chunkBox.isInside(p) && !level.getBlockState(p).is(Blocks.STONE_BRICK_STAIRS)) {
                    level.setBlock(p, air, 2);
                }
            }
            if ((y - ground) % 16 == 0) {
                set(level, chunkBox, p.set(cx, y, cz), Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
            }
        }
        // Landing on the pillar top, then a bridge towards the edge column of the build.
        int dx = Integer.signum(a[3] - a[0]);
        int dz = Integer.signum(a[4] - a[1]);
        for (int k = 0; k <= 3; k++) {
            p.set(cx + dx * k, top, cz + dz * k);
            if (chunkBox.isInside(p) && (k < 3 || level.getBlockState(p).isAir())) {
                level.setBlock(p, pillar, 2);
            }
        }
    }

    private static void set(WorldGenLevel level, BoundingBox box, BlockPos p, BlockState s) {
        if (box.isInside(p)) {
            level.setBlock(p, s, 2);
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
