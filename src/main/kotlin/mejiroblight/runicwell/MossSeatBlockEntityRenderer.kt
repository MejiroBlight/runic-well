package mejiroblight.runicwell

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context
import net.minecraft.world.item.ItemDisplayContext
import com.mojang.blaze3d.vertex.PoseStack

class MossSeatBlockEntityRenderer(context: Context) : BlockEntityRenderer<MossSeatBlockEntity> {
    override fun render(
        blockEntity: MossSeatBlockEntity,
        partialTick: Float,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int
    ) {
        val bait = blockEntity.bait
        if (bait.isEmpty) return

        poseStack.pushPose()
        poseStack.translate(0.5, 0.53, 0.5)
        poseStack.scale(0.32f, 0.32f, 0.32f)
        Minecraft.getInstance().itemRenderer.renderStatic(
            bait,
            ItemDisplayContext.FIXED,
            packedLight,
            packedOverlay,
            poseStack,
            buffer,
            blockEntity.level,
            blockEntity.blockPos.hashCode()
        )
        poseStack.popPose()
    }
}
