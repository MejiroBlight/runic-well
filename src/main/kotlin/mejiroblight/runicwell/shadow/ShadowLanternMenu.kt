package mejiroblight.runicwell.shadow

import mejiroblight.mejiro_core.ui.UiSlotMenu
import mejiroblight.runicwell.RunicWell
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.world.InteractionHand
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerData
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

class ShadowLanternMenu private constructor(
    id: Int,
    private val playerInventory: Inventory,
    private val lantern: ItemStack,
    private val hand: net.minecraft.world.InteractionHand,
    private val data: ContainerData
) : UiSlotMenu(RunicWell.SHADOW_LANTERN_MENU.get(), id) {
    private val fuelContainer = SimpleContainer(1)

    constructor(id: Int, inventory: Inventory, buffer: RegistryFriendlyByteBuf) :
        this(id, inventory, buffer.readVarInt())

    private constructor(id: Int, inventory: Inventory, handIndex: Int) :
        this(id, inventory, heldLantern(inventory, handIndex), hand(handIndex),
            clientData(heldLantern(inventory, handIndex)))

    constructor(
        id: Int,
        inventory: Inventory,
        lantern: ItemStack,
        hand: InteractionHand
    ) : this(id, inventory, lantern, hand, serverData(lantern))

    init {
        addUiSlot("fuel", object : Slot(fuelContainer, 0, 0, 0) {
            override fun mayPlace(stack: ItemStack): Boolean =
                light() < ShadowBanishingLanternItem.MAX_LIGHT && fuelRecipe(stack) != null

            override fun mayPickup(player: Player): Boolean = false

            override fun safeInsert(stack: ItemStack, amount: Int): ItemStack {
                if (!mayPlace(stack) || amount <= 0) return stack
                val recipe = fuelRecipe(stack) ?: return stack
                val available = minOf(amount, stack.count)
                val needed = (ShadowBanishingLanternItem.MAX_LIGHT - light() + recipe.amount - 1) / recipe.amount
                val consumed = minOf(available, needed)
                repeat(consumed) { ShadowBanishingLanternItem.addLight(lantern, recipe.amount) }
                setChanged()
                val remainder = stack.copy()
                remainder.shrink(consumed)
                return remainder
            }

            override fun set(stack: ItemStack) {
                if (stack.isEmpty || !mayPlace(stack)) return
                safeInsert(stack, stack.count)
            }
        })
        for (i in 9 until 36) addUiSlot("player.$i", playerInventory, i)
        for (i in 0 until 9) addUiSlot("player.$i", playerInventory, i)
        addDataSlots(data)
    }

    fun light(): Int = data.get(0).coerceIn(0, ShadowBanishingLanternItem.MAX_LIGHT)
    fun ghostFuel(): ItemStack {
        val options = fuelRecipes().flatMap { it.ingredient.items.toList() }
        if (options.isEmpty()) return ItemStack.EMPTY
        val tick = playerInventory.player.level().gameTime
        return options[((tick / 30) % options.size).toInt()].copy()
    }

    private fun fuelRecipes() =
        playerInventory.player.level().recipeManager
            .getAllRecipesFor(RunicWell.LANTERN_FUEL_TYPE.get()).map { it.value }

    fun playerSlots(): List<Slot> =
        (9 until 36).map { uiSlot("player.$it") } + (0 until 9).map { uiSlot("player.$it") }

    override fun stillValid(player: Player): Boolean {
        val held = heldStack(playerInventory, hand)
        return held === lantern && lantern.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get())
    }

    override fun quickMoveStack(player: Player, index: Int): ItemStack {
        val slot = slots.getOrNull(index) ?: return ItemStack.EMPTY
        if (!slot.hasItem()) return ItemStack.EMPTY
        val stack = slot.item
        val original = stack.copy()
        if (index == 0) return ItemStack.EMPTY
        val remainder = slots[0].safeInsert(stack, stack.count)
        if (remainder.count == stack.count) return ItemStack.EMPTY
        slot.setByPlayer(remainder)
        if (remainder.isEmpty) slot.setByPlayer(ItemStack.EMPTY)
        slot.onTake(player, original)
        return original
    }

    private fun fuelRecipe(stack: ItemStack): LanternFuelRecipe? {
        if (stack.isEmpty) return null
        return fuelRecipes().firstOrNull { it.ingredient.test(stack) }
    }

    companion object {
        private fun heldLantern(inventory: Inventory, hand: Int): ItemStack =
            heldStack(inventory, hand(hand))

        private fun hand(hand: Int): InteractionHand =
            InteractionHand.values().getOrNull(hand) ?: InteractionHand.MAIN_HAND

        private fun heldStack(inventory: Inventory, hand: InteractionHand): ItemStack =
            if (hand == InteractionHand.MAIN_HAND) inventory.getSelected()
            else inventory.offhand[0]

        private fun clientData(lantern: ItemStack): ContainerData =
            SimpleContainerData(1).also { it.set(0, ShadowBanishingLanternItem.light(lantern)) }

        private fun serverData(lantern: ItemStack): ContainerData = object : ContainerData {
            override fun get(index: Int): Int =
                if (index == 0) ShadowBanishingLanternItem.light(lantern) else throw IndexOutOfBoundsException(index)

            override fun set(index: Int, value: Int) = Unit
            override fun getCount(): Int = 1
        }
    }
}
