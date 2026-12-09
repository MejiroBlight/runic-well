package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class WellAmphibianGameTests {
    companion object {
        private fun clearNearbyMossSeats(helper: GameTestHelper, origin: BlockPos) {
            val level = helper.level
            for (x in origin.x - 16..origin.x + 16) {
                for (y in origin.y - 8..origin.y + 8) {
                    for (z in origin.z - 16..origin.z + 16) {
                        val pos = BlockPos(x, y, z)
                        if (level.getBlockState(pos).`is`(RunicWell.MOSS_SEAT.get())) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3)
                        }
                    }
                }
            }
            val bounds = AABB(
                origin.x - 16.0, origin.y - 8.0, origin.z - 16.0,
                origin.x + 17.0, origin.y + 9.0, origin.z + 17.0
            )
            level.getEntitiesOfClass(WellAmphibian::class.java, bounds).forEach { it.discard() }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellAmphibianCanSpawn(helper: GameTestHelper) {
            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(helper.level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setNoAi(true)
            val spawnPos = helper.absolutePos(BlockPos(2, 2, 2))
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(helper.level.addFreshEntity(amphibian)) { "Well Amphibian failed to spawn" }
            check(RunicWell.WELL_AMPHIBIAN_SPAWN_EGG.get() is net.minecraft.world.item.SpawnEggItem) {
                "Well Amphibian spawn egg was not registered"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", batch = "amphibian_home", timeoutTicks = 300)
        fun wellAmphibianResistsEffectsAndRecognizesMossSeat(helper: GameTestHelper) {
            val level = helper.level
            val spawnPos = helper.absolutePos(BlockPos(2, 2, 2))
            clearNearbyMossSeats(helper, spawnPos)
            val seat = spawnPos.offset(3, 0, 0)
            for (x in spawnPos.x - 2..seat.x + 2) {
                for (z in spawnPos.z - 2..spawnPos.z + 2) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            level.setBlock(seat, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(level.addFreshEntity(amphibian))
            val candidatePath = listOf(
                seat.north(),
                seat.south(),
                seat.east(),
                seat.west()
            ).any { amphibian.navigation.createPath(it, 0)?.canReach() == true }
            check(candidatePath) {
                "The Moss Seat should be path-reachable"
            }
            check(!amphibian.canBeAffected(MobEffectInstance(MobEffects.WITHER, 100)))
            check(!amphibian.canBeAffected(MobEffectInstance(MobEffects.BLINDNESS, 100)))
            check(amphibian.canBeAffected(MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100)))

            level.setDayTime(14000L)
            helper.runAfterDelay(20) {
                val home = amphibian.homePosition
                    ?: error(
                        "Well Amphibian did not recognize the Moss Seat as its home; " +
                            "mob=${amphibian.blockPosition()}, seat=${level.getBlockState(seat)}, " +
                            "reachable=${listOf(seat.north(), seat.south(), seat.east(), seat.west()).map { pos ->
                                amphibian.navigation.createPath(pos, 0)?.canReach()
                            }}"
                    )
                check(home == seat) {
                    "Well Amphibian should use the Moss Seat as its home"
                }
                val target = amphibian.navigation.targetPos
                check(amphibian.navigation.isInProgress && target != null && target.distSqr(home) <= 9L
                ) {
                    "Well Amphibian did not path back to its Moss Seat at night"
                }
                helper.succeed()
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellAmphibianGetsLandSpeedBonus(helper: GameTestHelper) {
            val spawnPos = helper.absolutePos(BlockPos(2, 2, 2))
            helper.level.setBlock(spawnPos.below(), Blocks.STONE.defaultBlockState(), 3)
            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(helper.level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setNoAi(true)
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(helper.level.addFreshEntity(amphibian))
            helper.runAfterDelay(2) {
                val speed = amphibian.getAttributeValue(Attributes.MOVEMENT_SPEED)
                check(speed >= 1.5) { "Land movement speed was not increased: $speed" }
                helper.succeed()
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellAmphibianTreatsShadowAsWater(helper: GameTestHelper) {
            val level = helper.level
            val fluidPos = helper.absolutePos(BlockPos(2, 2, 2))
            level.setBlock(
                fluidPos,
                RunicWell.MELTING_SHADOW_BLOCK.get()!!.defaultBlockState(),
                3
            )
            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setNoAi(true)
            amphibian.setPos(fluidPos.x + 0.5, fluidPos.y + 0.1, fluidPos.z + 0.5)
            check(level.addFreshEntity(amphibian))
            check(amphibian.isInWater) {
                "Well Amphibian should use water movement in Melting Shadow"
            }
            check(amphibian.isInWaterOrBubble) {
                "Well Amphibian should use water-like swimming behavior in Melting Shadow"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellAmphibianCannotBePickedUpWithBucket(helper: GameTestHelper) {
            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(helper.level)
                ?: error("Unable to create the Well Amphibian")
            val spawnPos = helper.absolutePos(BlockPos(2, 2, 2))
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(helper.level.addFreshEntity(amphibian))

            val player = FakePlayerFactory.getMinecraft(helper.level)
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.BUCKET))
            val result = amphibian.mobInteract(player, InteractionHand.MAIN_HAND)
            check(result == InteractionResult.PASS)
            check(amphibian.isAlive && player.getItemInHand(InteractionHand.MAIN_HAND).`is`(Items.BUCKET)) {
                "The Well Amphibian was picked up or the bucket was consumed"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", batch = "amphibian_seat_claims", timeoutTicks = 300)
        fun wellAmphibiansClaimDistinctReachableMossSeats(helper: GameTestHelper) {
            val level = helper.level
            val seatPositions = listOf(
                helper.absolutePos(BlockPos(2, 1, 2)),
                helper.absolutePos(BlockPos(7, 1, 2))
            )
            clearNearbyMossSeats(helper, seatPositions.first())
            for (x in seatPositions.first().x - 1..seatPositions.last().x + 1) {
                for (z in seatPositions.first().z - 1..seatPositions.first().z + 1) {
                    level.setBlock(BlockPos(x, seatPositions.first().y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            for (pos in seatPositions) {
                level.setBlock(pos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            }

            val spawnPositions = listOf(
                helper.absolutePos(BlockPos(2, 2, 2)),
                helper.absolutePos(BlockPos(7, 2, 2))
            )
            val amphibians = spawnPositions.map { pos ->
                val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                    ?: error("Unable to create the Well Amphibian")
                amphibian.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
                check(level.addFreshEntity(amphibian))
                amphibian
            }

            level.setDayTime(14000L)
            helper.runAfterDelay(30) {
                val homes = amphibians.mapNotNull { it.homePosition }
                check(homes.size == amphibians.size && homes.toSet().size == amphibians.size) {
                    "Each Well Amphibian should claim a different Moss Seat; " +
                        "homes=${amphibians.map { it.homePosition }}, positions=${amphibians.map { it.blockPosition() }}, " +
                        "seatPaths=${amphibians.map { amphibian ->
                            seatPositions.map { seat ->
                                listOf(seat.north(), seat.south(), seat.east(), seat.west()).map { pos ->
                                    amphibian.navigation.createPath(pos, 0)?.canReach()
                                }
                            }
                        }}"
                }
                check(homes.all { home -> seatPositions.any { it == home } }) {
                    "Well Amphibians should recognize only Moss Seats as home"
                }
                helper.succeed()
            }
        }
    }
}
