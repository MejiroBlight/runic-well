package mejiroblight.runicwell.well

import io.netty.buffer.ByteBuf
import mejiroblight.runicwell.RunicWell
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import net.neoforged.neoforge.network.handling.IPayloadContext

data class SelectWellRecipe(val containerId: Int, val recipe: ResourceLocation) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SelectWellRecipe> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SelectWellRecipe>(
            ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "select_well_recipe"))
        val CODEC: StreamCodec<ByteBuf, SelectWellRecipe> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SelectWellRecipe::containerId,
            ResourceLocation.STREAM_CODEC, SelectWellRecipe::recipe,
            ::SelectWellRecipe
        )

        fun register(event: RegisterPayloadHandlersEvent) {
            event.registrar("1").playToServer(TYPE, CODEC, ::handle)
        }

        private fun handle(payload: SelectWellRecipe, context: IPayloadContext) {
            val player = context.player()
            val menu = player.containerMenu as? WellMenu ?: return
            if (menu.containerId == payload.containerId && menu.stillValid(player)) menu.select(payload.recipe)
        }
    }
}
