package mejiroblight.runicwell.shadow

import mejiroblight.runicwell.RunicWell
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.CustomData
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.Level

class ShadowBanishingLanternItem(properties: Properties) : Item(properties) {
    override fun use(
        level: Level,
        player: Player,
        hand: InteractionHand
    ): InteractionResultHolder<ItemStack> {
        val stack = player.getItemInHand(hand)
        if (player is ServerPlayer) {
            player.openMenu(SimpleMenuProvider(
                { id, inventory, opener -> ShadowLanternMenu(id, inventory, opener.getItemInHand(hand), hand) },
                Component.translatable("container.runicwell.shadow_lantern")
            )) { buffer -> buffer.writeVarInt(hand.ordinal) }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide)
    }

    override fun appendHoverText(
        stack: ItemStack,
        context: TooltipContext,
        tooltip: MutableList<Component>,
        flag: TooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltip, flag)
        tooltip.add(Component.translatable("tooltip.runicwell.shadow_lantern.light",
            light(stack), MAX_LIGHT))
    }

    companion object {
        const val MAX_LIGHT = 3600
        private const val LIGHT_KEY = "Light"

        fun light(stack: ItemStack): Int =
            stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getInt(LIGHT_KEY).coerceIn(0, MAX_LIGHT)

        fun addLight(stack: ItemStack, amount: Int): Int {
            val current = light(stack)
            val added = amount.coerceAtMost(MAX_LIGHT - current)
            if (added > 0) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack) { tag: CompoundTag ->
                    tag.putInt(LIGHT_KEY, current + added)
                }
            }
            return added
        }

        fun removeLight(stack: ItemStack, amount: Int): Int {
            val current = light(stack)
            val removed = amount.coerceAtMost(current)
            if (removed > 0) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack) { tag: CompoundTag ->
                    tag.putInt(LIGHT_KEY, current - removed)
                }
            }
            return removed
        }
    }
}
