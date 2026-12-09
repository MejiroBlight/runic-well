package mejiroblight.runicwell.shadow

import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions
import net.neoforged.neoforge.fluids.BaseFlowingFluid
import net.neoforged.neoforge.fluids.FluidType
import java.util.function.Consumer

class ShadowFluidType : FluidType(
    Properties.create()
        .descriptionId("block.runicwell.melting_shadow")
        .canConvertToSource(false)
        .canSwim(false)
        .motionScale(0.002)
        .density(1800)
        .viscosity(6000)
) {
    @Suppress("DEPRECATION")
    override fun initializeClient(consumer: Consumer<IClientFluidTypeExtensions>) {
        consumer.accept(object : IClientFluidTypeExtensions {
            override fun getStillTexture() =
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/water_still")

            override fun getFlowingTexture() =
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/water_flow")

            override fun getTintColor(): Int = 0xFF17224F.toInt()
        })
    }
}

class ShadowSource(properties: Properties) : BaseFlowingFluid.Source(properties)

class ShadowFlowing(properties: Properties) : BaseFlowingFluid.Flowing(properties)

class ShadowLiquidBlock(fluid: BaseFlowingFluid, properties: BlockBehaviour.Properties) :
    LiquidBlock(fluid, properties) {
    override fun entityInside(state: BlockState, level: Level, pos: BlockPos, entity: Entity) {
        super.entityInside(state, level, pos, entity)
        if (level.isClientSide || entity !is LivingEntity) return

        if (entity.getEffect(MobEffects.BLINDNESS)?.duration?.let { it > 40 } != true) {
            entity.addEffect(MobEffectInstance(MobEffects.BLINDNESS, 60, 0, true, true))
        }
        if (entity.getEffect(MobEffects.WITHER)?.let { it.amplifier >= 1 && it.duration > 40 } != true) {
            entity.addEffect(MobEffectInstance(MobEffects.WITHER, 60, 1, true, true))
        }
    }
}
