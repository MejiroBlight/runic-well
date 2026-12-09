package mejiroblight.runicwell.shadow

import mejiroblight.runicwell.RunicWell
import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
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
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.tick.EntityTickEvent
import java.util.function.Consumer

class ShadowFluidType : FluidType(
    Properties.create()
        .descriptionId("block.runicwell.melting_shadow")
        .canConvertToSource(false)
        .canSwim(true)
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
        applyShadowEffects(entity, level)
    }
}

object ShadowFluidEffects {
    fun register() {
        NeoForge.EVENT_BUS.addListener(::onEntityTick)
    }

    private fun onEntityTick(event: EntityTickEvent.Post) {
        val entity = event.entity as? LivingEntity ?: return
        val level = entity.level()
        if (level.isClientSide || !touchesShadow(entity)) return
        applyShadowEffects(entity, entity.level())
    }

    private fun touchesShadow(entity: Entity): Boolean {
        val bounds = entity.boundingBox
        val level = entity.level()
        for (x in Mth.floor(bounds.minX)..Mth.floor(bounds.maxX)) {
            for (y in Mth.floor(bounds.minY)..Mth.floor(bounds.maxY)) {
                for (z in Mth.floor(bounds.minZ)..Mth.floor(bounds.maxZ)) {
                    if (level.getFluidState(BlockPos(x, y, z)).type === RunicWell.MELTING_SHADOW.get()) {
                        return true
                    }
                }
            }
        }
        return false
    }
}

private fun applyShadowEffects(entity: Entity, level: Level) {
    if (level.isClientSide || entity !is LivingEntity) return

    if (entity.getEffect(MobEffects.BLINDNESS)?.duration?.let { it > 40 } != true) {
        entity.addEffect(MobEffectInstance(MobEffects.BLINDNESS, 60, 0, true, true))
    }
    if (entity.getEffect(MobEffects.WITHER)?.let { it.amplifier >= 1 && it.duration > 40 } != true) {
        entity.addEffect(MobEffectInstance(MobEffects.WITHER, 60, 1, true, true))
    }
}
