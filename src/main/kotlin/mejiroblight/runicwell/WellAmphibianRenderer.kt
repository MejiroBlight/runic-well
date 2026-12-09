package mejiroblight.runicwell

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.model.AxolotlModel
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.MobRenderer
import net.minecraft.resources.ResourceLocation

class WellAmphibianRenderer(context: EntityRendererProvider.Context) :
    MobRenderer<WellAmphibian, AxolotlModel<WellAmphibian>>(
        context,
        AxolotlModel(context.bakeLayer(ModelLayers.AXOLOTL)),
        0.5f
    ) {
    override fun getTextureLocation(entity: WellAmphibian): ResourceLocation = TEXTURE

    override fun getRenderType(
        entity: WellAmphibian,
        bodyVisible: Boolean,
        translucent: Boolean,
        glowing: Boolean
    ): RenderType? = if (bodyVisible) RenderType.entityTranslucent(TEXTURE) else null

    override fun render(
        entity: WellAmphibian,
        entityYaw: Float,
        partialTick: Float,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int
    ) {
        val tintedBuffers = MultiBufferSource { renderType ->
            PaleBlueVertexConsumer(bufferSource.getBuffer(renderType))
        }
        super.render(entity, entityYaw, partialTick, poseStack, tintedBuffers, FULL_BRIGHT)
    }

    private class PaleBlueVertexConsumer(private val delegate: VertexConsumer) : VertexConsumer by delegate {
        override fun setColor(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer =
            delegate.setColor(red * RED / 255, green * GREEN / 255, blue, alpha * ALPHA / 255)
    }

    companion object {
        private val TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/axolotl/axolotl_blue.png")
        private const val RED = 160
        private const val GREEN = 215
        private const val ALPHA = 190
        private const val FULL_BRIGHT = 15728880
    }
}
