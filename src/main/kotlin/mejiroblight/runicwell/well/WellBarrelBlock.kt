package mejiroblight.runicwell.well

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BarrelBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.Containers
import mejiroblight.runicwell.RunicWell
import net.minecraft.world.phys.BlockHitResult

class WellBarrelBlock(properties: BlockBehaviour.Properties) : BaseEntityBlock(properties) {
    init {
        registerDefaultState(stateDefinition.any().setValue(BarrelBlock.FACING, Direction.NORTH))
    }

    override fun codec(): MapCodec<WellBarrelBlock> = CODEC

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(BarrelBlock.FACING)
    }

    override fun rotate(state: BlockState, rotation: Rotation): BlockState =
        state.setValue(BarrelBlock.FACING, rotation.rotate(state.getValue(BarrelBlock.FACING)))

    override fun mirror(state: BlockState, mirror: Mirror): BlockState =
        state.rotate(mirror.getRotation(state.getValue(BarrelBlock.FACING)))

    override fun getRenderShape(state: BlockState): RenderShape = RenderShape.MODEL

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity = WellBlockEntity(pos, state)

    override fun <T : BlockEntity> getTicker(
        level: Level, state: BlockState, type: BlockEntityType<T>
    ): BlockEntityTicker<T>? = if (level.isClientSide) null else
        createTickerHelper(type, RunicWell.WELL_BLOCK_ENTITY.get()) { _, _, _, well -> well.tick() }

    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, newState: BlockState, isMoving: Boolean) {
        if (!state.`is`(newState.block) && !level.isClientSide) {
            val well = level.getBlockEntity(pos) as? WellBlockEntity
            if (well != null) Containers.dropContents(level, pos, well.inventory)
        }
        super.onRemove(state, level, pos, newState, isMoving)
    }

    override fun useWithoutItem(
        state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult
    ): InteractionResult {
        if (player is ServerPlayer) {
            val well = level.getBlockEntity(pos) as? WellBlockEntity
                ?: error("Missing Runic Well block entity at $pos")
            player.openMenu(well) { it.writeBlockPos(pos) }
        }
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun useItemOn(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hitResult: BlockHitResult
    ): ItemInteractionResult {
        useWithoutItem(state, level, pos, player, hitResult)
        return ItemInteractionResult.sidedSuccess(level.isClientSide)
    }

    companion object {
        val CODEC: MapCodec<WellBarrelBlock> = simpleCodec(::WellBarrelBlock)
    }
}
