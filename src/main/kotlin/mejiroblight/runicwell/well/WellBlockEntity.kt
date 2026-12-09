package mejiroblight.runicwell.well

import mejiroblight.runicwell.RunicWell
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.core.NonNullList
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.ContainerHelper
import net.minecraft.world.Containers
import net.minecraft.world.MenuProvider
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeInput
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.WorldlyContainer
import net.minecraft.core.Direction
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState

class WellBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(RunicWell.WELL_BLOCK_ENTITY.get(), pos, state), MenuProvider, WorldlyContainer {
    val inventory = object : SimpleContainer(5) {
        override fun setChanged() {
            super.setChanged()
            this@WellBlockEntity.setChanged()
        }
    }
    var selectedId: ResourceLocation? = null
        private set
    var progress: Int = 0
        private set
    private var lastRecipe: WellRecipe? = null

    fun selectedRecipe(): WellRecipe? =
        selectedId?.let { level?.recipeManager?.byKey(it)?.orElse(null)?.value() as? WellRecipe }

    fun selectRecipe(id: ResourceLocation): Boolean {
        val server = level as? ServerLevel ?: return false
        val recipe = server.recipeManager.byKey(id).orElse(null)?.value() as? WellRecipe ?: return false
        if (selectedId == id) return true
        dropInputs(server)
        selectedId = id
        lastRecipe = recipe
        progress = 0
        setChanged()
        return true
    }

    private fun dropInputs(level: ServerLevel) {
        for (i in 0 until 4) {
            val stack = inventory.removeItemNoUpdate(i)
            if (!stack.isEmpty) Containers.dropItemStack(level, worldPosition.x.toDouble(),
                worldPosition.y.toDouble(), worldPosition.z.toDouble(), stack)
        }
        inventory.setChanged()
    }

    fun tick() {
        val server = level as? ServerLevel ?: return
        val id = selectedId ?: return
        val recipe = selectedRecipe()
        if (recipe == null) {
            dropInputs(server)
            selectedId = null
            lastRecipe = null
            progress = 0
            setChanged()
            return
        }
        if (lastRecipe != null && lastRecipe !== recipe) {
            dropInputs(server)
            progress = 0
        }
        lastRecipe = recipe
        var invalidInput = false
        for (i in 0 until 4) {
            val stack = inventory.getItem(i)
            if (!stack.isEmpty && recipe.inputs.getOrNull(i)?.ingredient?.test(stack) != true) {
                val removed = inventory.removeItemNoUpdate(i)
                Containers.dropItemStack(server, worldPosition.x.toDouble(), worldPosition.y.toDouble(),
                    worldPosition.z.toDouble(), removed)
                invalidInput = true
            }
        }
        if (invalidInput) {
            progress = 0
            inventory.setChanged()
        }
        val input = object : RecipeInput {
            override fun getItem(slot: Int): ItemStack = inventory.getItem(slot)
            override fun size(): Int = 4
        }
        if (!recipe.matches(input, server)) {
            if (progress != 0) {
                progress = 0
                setChanged()
            }
            return
        }
        val output = inventory.getItem(4)
        val result = recipe.result
        if (!output.isEmpty && (!ItemStack.isSameItemSameComponents(output, result) ||
                output.count + result.count > output.maxStackSize)) return
        if (output.isEmpty && result.count > result.maxStackSize) return
        if (progress >= recipe.time - 1) {
            recipe.inputs.forEachIndexed { index, ingredient -> inventory.removeItem(index, ingredient.count) }
            if (output.isEmpty) inventory.setItem(4, result.copy()) else output.grow(result.count)
            progress = 0
            server.playSound(null, worldPosition, SoundEvents.BUCKET_FILL,
                SoundSource.BLOCKS, 1f, 1f)
        } else {
            progress++
        }
        setChanged()
    }

    override fun getContainerSize(): Int = inventory.containerSize
    override fun isEmpty(): Boolean = inventory.isEmpty
    override fun getItem(slot: Int): ItemStack = inventory.getItem(slot)
    override fun removeItem(slot: Int, amount: Int): ItemStack = inventory.removeItem(slot, amount)
    override fun removeItemNoUpdate(slot: Int): ItemStack = inventory.removeItemNoUpdate(slot)
    override fun setItem(slot: Int, stack: ItemStack) {
        inventory.setItem(slot, stack)
    }
    override fun stillValid(player: Player): Boolean =
        level?.getBlockEntity(worldPosition) === this &&
            player.distanceToSqr(worldPosition.x + 0.5, worldPosition.y + 0.5, worldPosition.z + 0.5) <= 64.0
    override fun clearContent() = inventory.clearContent()
    override fun canPlaceItem(slot: Int, stack: ItemStack): Boolean =
        slot in 0..3 && selectedRecipe()?.inputs?.getOrNull(slot)?.ingredient?.test(stack) == true
    override fun getSlotsForFace(side: Direction): IntArray = when (side) {
        Direction.DOWN -> intArrayOf(4)
        else -> intArrayOf(0, 1, 2, 3)
    }
    override fun canPlaceItemThroughFace(slot: Int, stack: ItemStack, direction: Direction?): Boolean =
        direction != Direction.DOWN && canPlaceItem(slot, stack)
    override fun canTakeItemThroughFace(slot: Int, stack: ItemStack, direction: Direction): Boolean =
        direction == Direction.DOWN && slot == 4

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        val items = NonNullList.withSize(5, ItemStack.EMPTY)
        for (i in 0 until 5) items[i] = inventory.getItem(i)
        ContainerHelper.saveAllItems(tag, items, registries)
        selectedId?.let { tag.putString("recipe", it.toString()) }
        tag.putInt("progress", progress)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        val items = NonNullList.withSize(5, ItemStack.EMPTY)
        ContainerHelper.loadAllItems(tag, items, registries)
        for (i in 0 until 5) inventory.setItem(i, items[i])
        selectedId = if (tag.contains("recipe")) ResourceLocation.parse(tag.getString("recipe")) else null
        progress = tag.getInt("progress").coerceAtLeast(0)
        lastRecipe = null
    }

    override fun getDisplayName(): Component = Component.translatable("container.runicwell.well")
    override fun createMenu(id: Int, inventory: Inventory, player: Player): AbstractContainerMenu =
        WellMenu(id, inventory, this)
}
