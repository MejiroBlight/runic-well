package mejiroblight.runicwell

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

class MossSeatBlock(properties: BlockBehaviour.Properties) : BaseEntityBlock(properties) {
    override fun codec(): MapCodec<MossSeatBlock> = CODEC

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity =
        MossSeatBlockEntity(pos, state)

    override fun getRenderShape(state: BlockState): RenderShape = RenderShape.MODEL

    override fun getShape(
        state: BlockState,
        level: BlockGetter,
        pos: BlockPos,
        context: CollisionContext
    ): VoxelShape = SHAPE

    override fun useWithoutItem(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hitResult: BlockHitResult
    ): InteractionResult {
        val seat = level.getBlockEntity(pos) as? MossSeatBlockEntity
            ?: error("Missing Moss Seat block entity at $pos")
        if (!seat.hasBait) return InteractionResult.PASS
        if (!level.isClientSide) retrieveBait(level, pos, player, seat)
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun useItemOn(
        stack: ItemStack,
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hitResult: BlockHitResult
    ): ItemInteractionResult {
        val seat = level.getBlockEntity(pos) as? MossSeatBlockEntity
            ?: error("Missing Moss Seat block entity at $pos")
        if (seat.hasBait) {
            if (!level.isClientSide) retrieveBait(level, pos, player, seat)
            return ItemInteractionResult.sidedSuccess(level.isClientSide)
        }
        if (!isRawFish(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
        if (level.isClientSide) return ItemInteractionResult.sidedSuccess(true)

        seat.setBait(stack)
        if (!player.isCreative) stack.shrink(1)
        callNearbyAmphibian(level, pos)
        return ItemInteractionResult.sidedSuccess(false)
    }

    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, newState: BlockState, isMoving: Boolean) {
        if (!state.`is`(newState.block) && !level.isClientSide) {
            val seat = level.getBlockEntity(pos) as? MossSeatBlockEntity
            val bait = seat?.takeBait() ?: ItemStack.EMPTY
            if (!bait.isEmpty) {
                Containers.dropItemStack(
                    level,
                    pos.x + 0.5,
                    pos.y + 0.5,
                    pos.z + 0.5,
                    bait
                )
            }
        }
        super.onRemove(state, level, pos, newState, isMoving)
    }

    private fun callNearbyAmphibian(level: Level, pos: BlockPos) {
        val amphibians = level.getEntitiesOfClass(
            WellAmphibian::class.java,
            AABB(pos).inflate(BAIT_ATTRACTION_RANGE)
        ).filter { it.isAlive }
        if (amphibians.isNotEmpty()) {
            amphibians[level.random.nextInt(amphibians.size)].interruptForMeal(pos)
        }
    }

    private fun retrieveBait(level: Level, pos: BlockPos, player: Player, seat: MossSeatBlockEntity) {
        val bait = seat.takeBait()
        if (bait.isEmpty) return
        if (!player.inventory.add(bait) && !bait.isEmpty) {
            Containers.dropItemStack(level, pos.x + 0.5, pos.y + 0.5, pos.z + 0.5, bait)
        }
    }

    private fun isRawFish(stack: ItemStack): Boolean =
        stack.`is`(Items.COD) || stack.`is`(Items.SALMON) || stack.`is`(Items.TROPICAL_FISH)

    companion object {
        private const val BAIT_ATTRACTION_RANGE = 16.0
        val CODEC: MapCodec<MossSeatBlock> = simpleCodec(::MossSeatBlock)
        private val SHAPE = Shapes.or(
            Shapes.box(0.0, 0.0, 0.0, 0.125, 0.4375, 0.125),
            Shapes.box(0.0, 0.0, 0.875, 0.125, 0.4375, 1.0),
            Shapes.box(0.875, 0.0, 0.0, 1.0, 0.4375, 0.125),
            Shapes.box(0.875, 0.0, 0.875, 1.0, 0.4375, 1.0),
            Shapes.box(0.0, 0.125, 0.0, 1.0, 0.4375, 1.0)
        )
    }
}
