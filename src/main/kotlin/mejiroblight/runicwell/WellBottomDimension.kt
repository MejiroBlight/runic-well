package mejiroblight.runicwell

import mejiroblight.runicwell.shadow.ShadowBanishingLanternItem
import mejiroblight.runicwell.well.RunicWellStructure
import mejiroblight.runicwell.well.WellSavedData
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.portal.DimensionTransition
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.level.BlockEvent
import net.neoforged.neoforge.event.tick.PlayerTickEvent

object WellBottomDimension {
    private const val FUEL_INTERVAL_TICKS = 20
    private val arrival = Vec3(0.5, 64.0, 0.5)

    fun register() {
        NeoForge.EVENT_BUS.addListener(::onPortalClick)
        NeoForge.EVENT_BUS.addListener(::onPlayerTick)
        NeoForge.EVENT_BUS.addListener(::onBlockBreak)
        NeoForge.EVENT_BUS.addListener(::onBlockPlace)
        NeoForge.EVENT_BUS.addListener(::onRightClickBlock)
        NeoForge.EVENT_BUS.addListener(::onRightClickItem)
    }

    private fun onPortalClick(event: PlayerInteractEvent.RightClickBlock) {
        val level = event.level as? ServerLevel ?: return
        if (!event.itemStack.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) ||
            !level.getBlockState(event.pos).`is`(Blocks.BARRIER)
        ) return

        val isFourthLayerCenter = WellSavedData.get(level).all().any { well ->
            val center = RunicWellStructure.fourthLayerCenter(well.candidate)
            center == event.pos && level.getBlockState(center).`is`(Blocks.BARRIER)
        }
        if (!isFourthLayerCenter) return

        val player = event.entity as? ServerPlayer ?: return
        val target = player.server.getLevel(RunicWell.WELL_BOTTOM_DIMENSION)
        if (target == null) {
            RunicWell.LOGGER.error("Well Bottom dimension is not available on this server")
            player.displayClientMessage(Component.translatable("message.runicwell.dimension_unavailable"), true)
            event.cancellationResult = InteractionResult.SUCCESS
            event.isCanceled = true
            return
        }

        player.changeDimension(
            DimensionTransition(
                target,
                arrival,
                Vec3.ZERO,
                player.yRot,
                player.xRot,
                DimensionTransition.DO_NOTHING
            )
        )
        event.cancellationResult = InteractionResult.SUCCESS
        event.isCanceled = true
    }

    private fun onPlayerTick(event: PlayerTickEvent.Post) {
        val player = event.entity as? ServerPlayer ?: return
        if (player.serverLevel().dimension() != RunicWell.WELL_BOTTOM_DIMENSION) return

        val lanterns = player.inventory.items + player.inventory.offhand
        if (player.tickCount % FUEL_INTERVAL_TICKS == 0) {
            lanterns.firstOrNull {
                it.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) &&
                    ShadowBanishingLanternItem.light(it) > 0
            }?.let {
                ShadowBanishingLanternItem.removeLight(it, 1)
                player.inventory.setChanged()
            }
        }

        val hasFuel = lanterns.any {
            it.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get()) &&
                ShadowBanishingLanternItem.light(it) > 0
        }
        if (!hasFuel) {
            if (player.getEffect(MobEffects.BLINDNESS)?.duration?.let { it > 40 } != true) {
                player.addEffect(MobEffectInstance(MobEffects.BLINDNESS, 60, 0, true, true))
            }
            if (player.getEffect(MobEffects.WITHER)?.let { it.amplifier >= 1 && it.duration > 40 } != true) {
                player.addEffect(MobEffectInstance(MobEffects.WITHER, 60, 1, true, true))
            }
        }
    }

    private fun onBlockBreak(event: BlockEvent.BreakEvent) {
        if (isWellBottom(event.level)) event.isCanceled = true
    }

    private fun onBlockPlace(event: BlockEvent.EntityPlaceEvent) {
        if (isWellBottom(event.level)) event.isCanceled = true
    }

    private fun onRightClickBlock(event: PlayerInteractEvent.RightClickBlock) {
        if (event.level is ServerLevel &&
            event.level.dimension() == RunicWell.WELL_BOTTOM_DIMENSION
        ) {
            event.cancellationResult = InteractionResult.FAIL
            event.isCanceled = true
        }
    }

    private fun onRightClickItem(event: PlayerInteractEvent.RightClickItem) {
        if (event.entity.level().dimension() == RunicWell.WELL_BOTTOM_DIMENSION &&
            !event.itemStack.`is`(RunicWell.SHADOW_BANISHING_LANTERN.get())
        ) {
            event.cancellationResult = InteractionResult.FAIL
            event.isCanceled = true
        }
    }

    private fun isWellBottom(level: LevelAccessor): Boolean =
        (level as? Level)?.dimension() == RunicWell.WELL_BOTTOM_DIMENSION
}
