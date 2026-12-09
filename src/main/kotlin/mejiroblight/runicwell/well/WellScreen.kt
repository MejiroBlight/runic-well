package mejiroblight.runicwell.well

import mejiroblight.mejiro_core.ui.AlignItems
import mejiroblight.mejiro_core.ui.Display
import mejiroblight.mejiro_core.ui.FlexDirection
import mejiroblight.mejiro_core.ui.Overflow
import mejiroblight.mejiro_core.ui.UiComponents
import mejiroblight.mejiro_core.ui.UiContainerScreen
import mejiroblight.mejiro_core.ui.UiNode
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeHolder
import net.neoforged.neoforge.network.PacketDistributor

class WellScreen(menu: WellMenu, inventory: Inventory, title: Component) :
    UiContainerScreen<WellMenu>(menu, inventory, title) {
    private val ui = UiComponents()

    init {
        imageWidth = 310
        imageHeight = 200
    }

    override fun createUi(): UiNode<*> = ui.div(
        { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).width(300).height(190)
            .gap(4).padding(5).backgroundColor("#FF26211F").border("#FF9A8465", 1) },
        ui.label({ it.textColor("#FFFFE4B0") }, Component.translatable("container.runicwell.well")),
        ui.div(
            { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).gap(6) },
            ui.each(
                { menu.recipes() },
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).width(100)
                    .gap(3).overflowY(Overflow.SCROLLABLE).padding(2).backgroundColor("#FF181715") },
                { recipe, _ -> recipeCard(recipe) }
            ),
            ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).width(186).gap(8).padding(3) },
                ui.div( 
                    { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                        .height(70).gap(7) },
                    ui.div(
                        { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).gap(1) },
                        inputRow(0, 1),
                        inputRow(2, 3)
                    ),
                    ui.progressBar({ it.width(64).height(10).backgroundColor("#FF51473D") },
                        menu::progress, { 1000 }),
                    ui.slot(menu.uiSlot("output"))
                ),
                ui.label({ it.textColor("#FFE7D8BF") }, Component.translatable("container.inventory")),
                ui.playerInventory(menu.playerSlots())
            )
        )
    )

    private fun inputRow(first: Int, second: Int): UiNode<*> = ui.div(
        { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).gap(1) },
        inputSlot(first), inputSlot(second)
    )

    private fun inputSlot(index: Int): UiNode<*> {
        val slot = menu.uiSlot("input.$index")
        return ui.slot(slot, ui.item {
            if (slot.hasItem()) ItemStack.EMPTY else
                menu.selectedRecipe()?.value()?.inputs?.getOrNull(index)?.let(::icon) ?: ItemStack.EMPTY
        }.ghost())
    }

    private fun icon(ingredient: WellIngredient): ItemStack {
        val options = ingredient.ingredient.items
        if (options.isEmpty()) return ItemStack.EMPTY
        val tick = Minecraft.getInstance().level?.gameTime ?: 0L
        return options[((tick / 40) % options.size).toInt()].copyWithCount(ingredient.count)
    }

    private fun recipeCard(holder: RecipeHolder<WellRecipe>): UiNode<*> =
        ui.state(
            { menu.selectedRecipe()?.id() },
            { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).width(88).height(40)
                .padding(2).gap(2).flexShrink(0f)
                .backgroundColor(if (menu.selectedRecipe()?.id() == holder.id()) "#FF665839" else "#FF3B3530") },
            ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).gap(3) },
                *(0 until 4).map { index ->
                    ui.item { holder.value().inputs.getOrNull(index)?.let(::icon) ?: ItemStack.EMPTY }
                }.toTypedArray()
            ),
            ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).gap(4).alignItems(AlignItems.CENTER) },
                ui.item(holder.value().result),
                ui.text({ it.textColor("#FFE7D8BF") }, "${holder.value().time / 20.0}s")
            )
        ).onClick {
            if (it.button() == 0) {
                Minecraft.getInstance().soundManager.play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f)
                )
                PacketDistributor.sendToServer(SelectWellRecipe(menu.containerId, holder.id()))
            }
        }

    override fun renderLabels(graphics: GuiGraphics, mouseX: Int, mouseY: Int) = Unit
}
