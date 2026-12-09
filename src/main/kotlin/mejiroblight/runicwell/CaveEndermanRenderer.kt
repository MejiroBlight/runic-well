package mejiroblight.runicwell

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.model.EndermanModel
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.MobRenderer
import net.minecraft.resources.ResourceLocation
import com.mojang.blaze3d.vertex.PoseStack

class CaveEndermanRenderer(context: EntityRendererProvider.Context) :
    MobRenderer<CaveEnderman, EndermanModel<CaveEnderman>>(
        context,
        EndermanModel(context.bakeLayer(ModelLayers.ENDERMAN)),
        0.5f
    ) {
    override fun getTextureLocation(entity: CaveEnderman): ResourceLocation = TEXTURE

    override fun getRenderType(
        entity: CaveEnderman,
        bodyVisible: Boolean,
        translucent: Boolean,
        glowing: Boolean
    ): RenderType? = if (bodyVisible) RenderType.entityTranslucent(TEXTURE) else null

    override fun render(
        entity: CaveEnderman,
        entityYaw: Float,
        partialTick: Float,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int
    ) {
        val tintedBuffers = MultiBufferSource { renderType ->
            PaleBlueVertexConsumer(bufferSource.getBuffer(renderType))
        }
        super.render(entity, entityYaw, partialTick, poseStack, tintedBuffers, packedLight)
    }

    protected override fun scale(entity: CaveEnderman, poseStack: PoseStack, partialTick: Float) {
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE)
    }

    private class PaleBlueVertexConsumer(private val delegate: VertexConsumer) : VertexConsumer by delegate {
        override fun setColor(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer =
            delegate.setColor(red * RED / 255, green * GREEN / 255, blue, alpha * ALPHA / 255)
    }

    companion object {
        private val TEXTURE = ResourceLocation.fromNamespaceAndPath(
            RunicWell.MODID,
            "textures/entity/cave_enderman.png"
        )
        private const val RED = 185
        private const val GREEN = 220
        private const val ALPHA = 185
        private const val MODEL_SCALE = 0.69f
    }
}
