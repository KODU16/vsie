package com.kodu16.vsie.content.thruster;

import com.kodu16.vsie.content.vectorthruster.VectorThrusterAim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.joml.Matrix3d;
import org.joml.Vector3d;

public class Initialize {
    public static Vector3d toVector3d(Direction direction) {
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }



    public static void initialize(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide()) return;

        final DirectionProperty FACING = BlockStateProperties.FACING;
        BlockEntity blockEntity = level.getBlockEntity(pos);

        if (blockEntity instanceof AbstractThrusterBlockEntity thrusterBlockEntity) {
            ThrusterData data = thrusterBlockEntity.getData();
            data.setDirectionY(toVector3d(state.getValue(FACING).getOpposite()));

            Direction facing = state.getValue(FACING);
            // Share the exact renderer basis with the dependency-free aiming solver.
            Matrix3d modelCoordAxis = VectorThrusterAim.installationBasis(
                    facing.getStepX(), facing.getStepY(), facing.getStepZ());
            data.setCoordAxis(modelCoordAxis);
        }
    }
}
