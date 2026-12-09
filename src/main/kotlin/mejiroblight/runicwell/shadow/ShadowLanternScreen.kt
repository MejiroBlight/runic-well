package mejiroblight.runicwell.shadow

import mejiroblight.mejiro_core.ui.AlignItems
import mejiroblight.mejiro_core.ui.JustifyContent
import mejiroblight.mejiro_core.ui.UiComponents
import mejiroblight.mejiro_core.ui.UiContainerScreen
import mejiroblight.mejiro_core.ui.UiNode
import mejiroblight.mejiro_core.ui.Display
import mejiroblight.mejiro_core.ui.FlexDirection
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

class ShadowLanternScreen(menu: ShadowLanternMenu, inventory: Inventory, title: Component) :
    UiContainerScreen<ShadowLanternMenu>(menu, inventory, title) {
    private val ui = UiComponents()

    init {
        imageWidth = 190
        imageHeight = 150
    }

    override fun createUi(): UiNode<*> = ui.div(
        { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).width(180).height(200)
            .gap(8).padding(8).backgroundColor("#FF26211F").border("#FF9A8465", 1) },
        ui.label({ it.textColor("#FFFFE4B0") }, Component.translatable("container.runicwell.shadow_lantern")),
        ui.text({ it.textColor("#FFE7D8BF") }) {
            Component.translatable("tooltip.runicwell.shadow_lantern.light",
                menu.light(), ShadowBanishingLanternItem.MAX_LIGHT).string
        },
        ui.div(
            { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).alignItems(AlignItems.CENTER) },
            ui.slot(
                menu.uiSlot("fuel"),
                ui.item(menu::ghostFuel).ghost()
            ).tooltip {
                listOf(
                    Component.translatable("tooltip.runicwell.shadow_lantern.fuel"),
                    Component.translatable("tooltip.runicwell.shadow_lantern.light",
                    menu.light(), ShadowBanishingLanternItem.MAX_LIGHT)
                )
            },
        ),
        ui.playerInventory(menu.playerSlots())
    )

    override fun renderLabels(graphics: GuiGraphics, mouseX: Int, mouseY: Int) = Unit
}
