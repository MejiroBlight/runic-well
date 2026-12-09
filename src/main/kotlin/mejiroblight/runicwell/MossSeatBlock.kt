package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

class MossSeatBlock(properties: BlockBehaviour.Properties) : Block(properties) {
    override fun getShape(
        state: BlockState,
        level: BlockGetter,
        pos: BlockPos,
        context: CollisionContext
    ): VoxelShape = SHAPE

    companion object {
        private val SHAPE = Shapes.or(
            Shapes.box(0.0, 0.0, 0.0, 0.125, 0.4375, 0.125),
            Shapes.box(0.0, 0.0, 0.875, 0.125, 0.4375, 1.0),
            Shapes.box(0.875, 0.0, 0.0, 1.0, 0.4375, 0.125),
            Shapes.box(0.875, 0.0, 0.875, 1.0, 0.4375, 1.0),
            Shapes.box(0.0, 0.125, 0.0, 1.0, 0.4375, 1.0)
        )
    }
}
