package com.eldenringcore.mechanic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.EnumProperty;
/**
 * Golden Boss Fog Gate block for Demigod arenas. Looks like a Nether portal recoloured to Elden Ring's
 * pale gold fog (animated swirl, thin plane, glow, portal hum). Closed it blocks the way; when the
 * arena opens it ({@link #OPEN}) it disappears. {@link #AXIS} turns the plane with the wall.
 */
public class FogGateBlock extends Block {
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape X_PLANE = Block.box(0, 0, 6, 16, 16, 10);
    private static final VoxelShape Z_PLANE = Block.box(6, 0, 0, 10, 16, 16);

    public FogGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(AXIS, Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN, AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // The plane faces the player who places it, like a doorway in front of them.
        Direction.Axis looking = context.getHorizontalDirection().getAxis();
        return defaultBlockState().setValue(AXIS, looking == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z);
    }

    private static VoxelShape plane(BlockState state) {
        return state.getValue(AXIS) == Direction.Axis.X ? X_PLANE : Z_PLANE;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : plane(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : plane(state);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(OPEN)) {
            return;
        }
        if (random.nextInt(100) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.PORTAL_AMBIENT,
                    SoundSource.BLOCKS, 0.25F, 1.4F + random.nextFloat() * 0.2F, false);
        }
        if (random.nextInt(3) == 0) {
            boolean x = state.getValue(AXIS) == Direction.Axis.X;
            double px = pos.getX() + (x ? random.nextDouble() : 0.5 + (random.nextDouble() - 0.5) * 0.3);
            double pz = pos.getZ() + (x ? 0.5 + (random.nextDouble() - 0.5) * 0.3 : random.nextDouble());
            level.addParticle(ParticleTypes.WAX_ON, px, pos.getY() + random.nextDouble(), pz, 0.0, 0.02, 0.0);
        }
    }
}
