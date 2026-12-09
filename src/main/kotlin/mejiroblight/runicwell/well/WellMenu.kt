package mejiroblight.runicwell.well

import mejiroblight.mejiro_core.ui.UiSlotMenu
import mejiroblight.runicwell.RunicWell
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.Container
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerData
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeHolder

class WellMenu private constructor(
    id: Int, private val playerInventory: Inventory, private val container: Container,
    private val well: WellBlockEntity?, private val data: ContainerData
) : UiSlotMenu(RunicWell.WELL_MENU.get(), id) {
    constructor(id: Int, inventory: Inventory, buffer: RegistryFriendlyByteBuf) :
        this(id, inventory, SimpleContainer(5), null, SimpleContainerData(3))

    constructor(id: Int, inventory: Inventory, well: WellBlockEntity) :
        this(id, inventory, well.inventory, well, serverData(well))

    init {
        for (i in 0 until 4) {
            addUiSlot("input.$i", object : Slot(container, i, 0, 0) {
                override fun mayPlace(stack: ItemStack): Boolean =
                    well?.canPlaceItem(i, stack)
                        ?: (selectedRecipe()?.value()?.inputs?.getOrNull(i)?.ingredient?.test(stack) == true)
            })
        }
        addUiSlot("output", object : Slot(container, 4, 0, 0) {
            override fun mayPlace(stack: ItemStack): Boolean = false
        })
        for (i in 9 until 36) addUiSlot("player.$i", playerInventory, i)
        for (i in 0 until 9) addUiSlot("player.$i", playerInventory, i)
        addDataSlots(data)
    }

    fun recipes(): List<RecipeHolder<WellRecipe>> =
        playerInventory.player.level().recipeManager.getAllRecipesFor(RunicWell.WELL_RECIPE_TYPE.get())
            .sortedBy { it.id().toString() }

    fun selectedRecipe(): RecipeHolder<WellRecipe>? {
        val index = ((data.get(1) shl 16) or (data.get(0) and 0xffff)) - 1
        return recipes().getOrNull(index)
    }

    fun progress(): Int = data.get(2)

    fun playerSlots(): List<Slot> =
        (9 until 36).map { uiSlot("player.$it") } + (0 until 9).map { uiSlot("player.$it") }

    fun select(id: ResourceLocation): Boolean = well?.selectRecipe(id) == true

    override fun stillValid(player: Player): Boolean {
        val entity = well ?: return true
        return entity.level?.getBlockEntity(entity.blockPos) === entity &&
            player.distanceToSqr(entity.blockPos.x + 0.5, entity.blockPos.y + 0.5, entity.blockPos.z + 0.5) <= 64.0
    }

    override fun quickMoveStack(player: Player, index: Int): ItemStack {
        val slot = slots.getOrNull(index) ?: return ItemStack.EMPTY
        if (!slot.hasItem()) return ItemStack.EMPTY
        val stack = slot.item
        val original = stack.copy()
        val moved = if (index < 5) {
            moveItemStackTo(stack, 5, slots.size, true)
        } else {
            var changed = false
            for (i in 0 until 4) {
                if (!stack.isEmpty && slots[i].mayPlace(stack) && moveItemStackTo(stack, i, i + 1, false)) changed = true
            }
            changed
        }
        if (!moved) return ItemStack.EMPTY
        if (stack.isEmpty) slot.setByPlayer(ItemStack.EMPTY) else slot.setChanged()
        slot.onTake(player, stack)
        return original
    }

    companion object {
        private fun serverData(well: WellBlockEntity): ContainerData = object : ContainerData {
            override fun get(index: Int): Int {
                val recipe = well.selectedRecipe()
                return when (index) {
                    0, 1 -> {
                        val recipes = well.level?.recipeManager
                            ?.getAllRecipesFor(RunicWell.WELL_RECIPE_TYPE.get())
                            ?.sortedBy { it.id().toString() }.orEmpty()
                        val selected = recipes.indexOfFirst { it.id() == well.selectedId } + 1
                        if (index == 0) selected and 0xffff else selected ushr 16
                    }
                    2 -> if (recipe == null) 0 else
                        (well.progress.toLong() * 1000 / recipe.time).coerceIn(0, 1000).toInt()
                    else -> throw IndexOutOfBoundsException(index)
                }
            }
            override fun set(index: Int, value: Int) = Unit
            override fun getCount(): Int = 3
        }
    }
}
