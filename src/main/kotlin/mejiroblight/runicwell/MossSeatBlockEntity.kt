package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.core.NonNullList
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.world.ContainerHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState

class MossSeatBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(RunicWell.MOSS_SEAT_BLOCK_ENTITY.get(), pos, state) {
    var bait: ItemStack = ItemStack.EMPTY
        private set

    val hasBait: Boolean
        get() = !bait.isEmpty

    fun setBait(stack: ItemStack) {
        check(bait.isEmpty && !stack.isEmpty)
        bait = stack.copyWithCount(1)
        sync()
    }

    fun takeBait(): ItemStack {
        val result = bait
        bait = ItemStack.EMPTY
        sync()
        return result
    }

    private fun sync() {
        setChanged()
        level?.sendBlockUpdated(blockPos, blockState, blockState, 3)
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        val items = NonNullList.withSize(1, ItemStack.EMPTY)
        items[0] = bait
        ContainerHelper.saveAllItems(tag, items, registries)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        val items = NonNullList.withSize(1, ItemStack.EMPTY)
        ContainerHelper.loadAllItems(tag, items, registries)
        bait = items[0]
    }

    override fun getUpdatePacket(): ClientboundBlockEntityDataPacket =
        ClientboundBlockEntityDataPacket.create(this)

    override fun getUpdateTag(registries: HolderLookup.Provider): CompoundTag =
        saveWithoutMetadata(registries)
}
