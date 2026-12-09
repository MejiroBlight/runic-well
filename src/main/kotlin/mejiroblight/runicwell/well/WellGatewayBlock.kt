package mejiroblight.runicwell.well

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.EndGatewayBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState

class WellGatewayBlock(properties: BlockBehaviour.Properties) : EndGatewayBlock(properties) {
    override fun codec(): MapCodec<EndGatewayBlock> = CODEC

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity =
        WellGatewayBlockEntity(pos, state)

    override fun entityInside(state: BlockState, level: Level, pos: BlockPos, entity: Entity) = Unit

    override fun <T : BlockEntity> getTicker(
        level: Level, state: BlockState, type: BlockEntityType<T>
    ): BlockEntityTicker<T>? = null

    companion object {
        val CODEC: MapCodec<EndGatewayBlock> = simpleCodec(::WellGatewayBlock)
    }
}
