package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.core.Direction
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class WellAmphibianGameTests {
    companion object {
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
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellAmphibianDoesNotDrownOrDryOutAndKeepsNormalSpeed(helper: GameTestHelper) {
            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(helper.level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setNoAi(true)
            val spawnPos = helper.absolutePos(BlockPos(2, 2, 2))
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(helper.level.addFreshEntity(amphibian))

            check(amphibian.isInvulnerableTo(helper.level.damageSources().drown())) {
                "Well Amphibian must ignore drowning damage"
            }
            check(amphibian.isInvulnerableTo(helper.level.damageSources().dryOut())) {
                "Well Amphibian must ignore dry-out damage"
            }
            val speed = amphibian.getAttribute(Attributes.MOVEMENT_SPEED)
                ?: error("Well Amphibian has no movement speed attribute")
            check(speed.value == speed.baseValue) {
                "Well Amphibian should keep its unmodified movement speed: ${speed.value}"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 4500)
        fun wellAmphibianCyclesBetweenWaterAndLand(helper: GameTestHelper) {
            val level = helper.level
            val spawnPos = helper.absolutePos(BlockPos(3, 3, 5))
            val seat = spawnPos.offset(4, 0, 0)
            for (x in spawnPos.x - 12..spawnPos.x + 16) {
                for (z in spawnPos.z - 12..spawnPos.z + 12) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                    level.setBlock(BlockPos(x, spawnPos.y - 2, z), Blocks.STONE.defaultBlockState(), 3)
                    level.setBlock(BlockPos(x, spawnPos.y - 3, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            for (x in spawnPos.x + 5..spawnPos.x + 8) {
                for (z in spawnPos.z - 1..spawnPos.z + 1) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.WATER.defaultBlockState(), 3)
                }
            }
            level.setBlock(seat, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)

            val waterPos = BlockPos(spawnPos.x + 5, spawnPos.y - 1, spawnPos.z)
            check(level.getFluidState(waterPos).`is`(net.minecraft.tags.FluidTags.WATER)) {
                "The habitat test water must be tagged as water"
            }

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(level.addFreshEntity(amphibian))

            fun waitForLand(ticksLeft: Int) {
                val amphibianPos = amphibian.blockPosition()
                if (level.getFluidState(amphibianPos).isEmpty &&
                    !level.getBlockState(amphibianPos.below()).getCollisionShape(level, amphibianPos.below()).isEmpty
                ) {
                    helper.succeed()
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not return to land after swimming; " +
                            "position=${amphibian.blockPosition()}, inWater=${amphibian.isInWaterOrBubble}"
                    )
                } else {
                    helper.runAfterDelay(10) { waitForLand(ticksLeft - 10) }
                }
            }

            fun waitForWater(ticksLeft: Int) {
                if (amphibian.isInWaterOrBubble) {
                    helper.runAfterDelay(10) {
                        check(amphibian.isInWaterOrBubble) {
                            "Well Amphibian did not stay in water after entering it"
                        }
                        waitForLand(2000)
                    }
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not find nearby water; " +
                        "position=${amphibian.blockPosition()}, target=${amphibian.navigation.targetPos}, " +
                        "path=${amphibian.navigation.isInProgress}, water=$waterPos"
                    )
                } else {
                    helper.runAfterDelay(10) { waitForWater(ticksLeft - 10) }
                }
            }

            helper.runAfterDelay(10) { waitForWater(2200) }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 400)
        fun mossSeatBaitAttractsOneAmphibianAndIsConsumed(helper: GameTestHelper) {
            val level = helper.level
            val origin = helper.absolutePos(BlockPos(2, 2, 2))
            for (x in origin.x - 1..origin.x + 5) {
                level.setBlock(BlockPos(x, origin.y - 1, origin.z), Blocks.STONE.defaultBlockState(), 3)
            }
            val seatPos = origin.offset(3, 0, 0)
            level.setBlock(seatPos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            val seat = level.getBlockEntity(seatPos) as? MossSeatBlockEntity
                ?: error("Moss Seat block entity was not created")
            seat.setBait(ItemStack(Items.COD))

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPos(origin.x + 0.5, origin.y.toDouble(), origin.z + 0.5)
            check(level.addFreshEntity(amphibian))
            amphibian.interruptForMeal(seatPos)

            fun waitForMeal(ticksLeft: Int) {
                if (!seat.hasBait) {
                    check(amphibian.blockPosition().distSqr(seatPos) <= 3L) {
                        "Well Amphibian consumed bait without reaching the Moss Seat"
                    }
                    helper.succeed()
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not eat Moss Seat bait; " +
                            "position=${amphibian.blockPosition()}, seat=$seatPos"
                    )
                } else {
                    helper.runAfterDelay(5) { waitForMeal(ticksLeft - 5) }
                }
            }

            helper.runAfterDelay(5) { waitForMeal(350) }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun mossSeatAcceptsAndRetrievesRawFish(helper: GameTestHelper) {
            val level = helper.level
            val pos = helper.absolutePos(BlockPos(2, 2, 2))
            level.setBlock(pos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            val state = level.getBlockState(pos)
            val player = FakePlayerFactory.getMinecraft(level)
            val fish = ItemStack(Items.SALMON, 2)
            player.setItemInHand(InteractionHand.MAIN_HAND, fish)
            val hit = BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)
            val block = RunicWell.MOSS_SEAT.get()

            state.useItemOn(fish, level, player, InteractionHand.MAIN_HAND, hit)
            val seat = level.getBlockEntity(pos) as? MossSeatBlockEntity
                ?: error("Moss Seat block entity was not created")
            check(seat.bait.`is`(Items.SALMON) && seat.bait.count == 1) {
                "Moss Seat did not store exactly one raw fish"
            }
            check(fish.count == 1) { "Placing raw fish did not consume exactly one item" }

            state.useWithoutItem(level, player, hit)
            check(!seat.hasBait) { "Moss Seat bait was not removed on retrieval" }
            check(player.inventory.countItem(Items.SALMON) == 2) {
                "Retrieved fish was not returned to the player's inventory"
            }
            helper.succeed()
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
            check(level.getFluidState(fluidPos).`is`(FluidTags.WATER)) {
                "Melting Shadow should be included in the amphibian swim-path fluid tag"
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
            for (bucket in listOf(Items.BUCKET, Items.WATER_BUCKET)) {
                val heldBucket = ItemStack(bucket)
                player.setItemInHand(InteractionHand.MAIN_HAND, heldBucket)
                val result = amphibian.mobInteract(player, InteractionHand.MAIN_HAND)
                check(result == InteractionResult.PASS)
                check(amphibian.isAlive && heldBucket.`is`(bucket) && heldBucket.count == 1) {
                    "The Well Amphibian was picked up or the bucket was consumed: $bucket"
                }
            }
            helper.succeed()
        }

    }
}
