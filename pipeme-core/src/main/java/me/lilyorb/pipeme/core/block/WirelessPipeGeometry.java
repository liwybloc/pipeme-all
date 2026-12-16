package me.lilyorb.pipeme.core.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WirelessPipeGeometry {
    private static final VoxelShape[] SHAPES = new VoxelShape[4096];
    private WirelessPipeGeometry() {
    }
    static {
        final double min = BasePipeBlock.CORE_MIN + 1, max = BasePipeBlock.CORE_MAX - 1;
        final var core = Block.box(min, min, min, max, max, max);
        final VoxelShape[] arms = {Block.box(BasePipeBlock.CORE_MIN, 0, BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MAX,
                                           min, BasePipeBlock.CORE_MAX),
                Block.box(BasePipeBlock.CORE_MIN, max, BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MAX, 16,
                        BasePipeBlock.CORE_MAX),
                Block.box(BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MIN, 0, BasePipeBlock.CORE_MAX,
                        BasePipeBlock.CORE_MAX, min),
                Block.box(BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MIN, max, BasePipeBlock.CORE_MAX,
                        BasePipeBlock.CORE_MAX, 16),
                Block.box(0, BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MIN, min, BasePipeBlock.CORE_MAX,
                        BasePipeBlock.CORE_MAX),
                Block.box(max, BasePipeBlock.CORE_MIN, BasePipeBlock.CORE_MIN, 16, BasePipeBlock.CORE_MAX,
                        BasePipeBlock.CORE_MAX)};
        for (int mask = 0; mask < 64; mask++) {
            var shape = core;
            for (int face = 0; face < 6; face++)
                if ((mask & 1 << face) != 0) shape = Shapes.or(shape, arms[face]);
            SHAPES[mask] = shape;
        }
    }
    public static VoxelShape shape(final BlockState state) {
        int connections = 0, ends = 0;
        for (int face = 0; face < 6; face++) {
            final BasePipeBlock.Connection connection = state.getValue(BasePipeBlock.FACES[face]);
            if (connection != BasePipeBlock.Connection.NONE) connections |= 1 << face;
            if (connection == BasePipeBlock.Connection.PROVIDER || connection == BasePipeBlock.Connection.DESTINATION)
                ends |= 1 << face;
        }
        final int key = connections | ends << 6;
        if (SHAPES[key] == null) SHAPES[key] = Shapes.or(SHAPES[connections], BasePipeBlock.machineEnds(ends));
        return SHAPES[key];
    }
}
