package mejiroblight.runicwell.well

import mejiroblight.runicwell.RunicWell
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity
import net.minecraft.world.level.block.state.BlockState

class WellGatewayBlockEntity(pos: BlockPos, state: BlockState) : TheEndGatewayBlockEntity(pos, state) {
    override fun isValidBlockState(state: BlockState): Boolean =
        state.`is`(RunicWell.WELL_GATEWAY.get())
}
