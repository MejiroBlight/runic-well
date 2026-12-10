package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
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
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 10000)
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
            amphibian.setPersistenceRequired()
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

            helper.runAfterDelay(10) { waitForWater(6000) }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 5000)
        fun wellAmphibianVisitsMossSeatHome(helper: GameTestHelper) {
            val level = helper.level
            val spawnPos = helper.absolutePos(BlockPos(2, 3, 2))
            val seat = spawnPos.offset(4, 0, 0)
            for (x in spawnPos.x - 2..spawnPos.x + 5) {
                for (z in spawnPos.z - 2..spawnPos.z + 2) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            level.setBlock(seat, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPersistenceRequired()
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(level.addFreshEntity(amphibian))

            fun waitForSeat(ticksLeft: Int) {
                if (amphibian.blockPosition().distSqr(seat) <= 1L) {
                    helper.succeed()
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not visit its Moss Seat home; " +
                            "position=${amphibian.blockPosition()}, seat=$seat"
                    )
                } else {
                    helper.runAfterDelay(10) { waitForSeat(ticksLeft - 10) }
                }
            }

            helper.runAfterDelay(10) { waitForSeat(3800) }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 600)
        fun wellAmphibianOpensAndClosesFenceGateOnPath(helper: GameTestHelper) {
            val level = helper.level
            val spawnPos = helper.absolutePos(BlockPos(2, 3, 2))
            val gatePos = spawnPos.offset(4, 0, 0)
            val seatPos = spawnPos.offset(8, 0, 0)
            for (x in spawnPos.x - 1..spawnPos.x + 10) {
                for (z in spawnPos.z - 5..spawnPos.z + 5) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            for (z in spawnPos.z - 5..spawnPos.z + 5) {
                level.setBlock(BlockPos(gatePos.x, spawnPos.y, z), Blocks.STONE.defaultBlockState(), 3)
                level.setBlock(BlockPos(gatePos.x, spawnPos.y + 1, z), Blocks.STONE.defaultBlockState(), 3)
            }
            level.setBlock(
                gatePos,
                Blocks.OAK_FENCE_GATE.defaultBlockState()
                    .setValue(FenceGateBlock.FACING, Direction.NORTH),
                3
            )
            level.setBlock(seatPos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            val seat = level.getBlockEntity(seatPos) as? MossSeatBlockEntity
                ?: error("Moss Seat block entity was not created")
            seat.setBait(ItemStack(Items.COD))

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(level.addFreshEntity(amphibian))
            amphibian.forceHomeAt(seatPos)

            fun waitForHomeAndGateClose(ticksLeft: Int) {
                if (amphibian.isHomeAtSeat(seatPos) &&
                    !level.getBlockState(gatePos).getValue(FenceGateBlock.OPEN)
                ) {
                    helper.succeed()
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not reach its Moss Seat and close the fence gate; " +
                            "atSeat=${amphibian.isHomeAtSeat(seatPos)}, " +
                            "gateOpen=${level.getBlockState(gatePos).getValue(FenceGateBlock.OPEN)}, " +
                            "position=${amphibian.blockPosition()}"
                    )
                } else {
                    helper.runAfterDelay(5) { waitForHomeAndGateClose(ticksLeft - 5) }
                }
            }

            fun waitForGateOpen(ticksLeft: Int) {
                if (level.getBlockState(gatePos).getValue(FenceGateBlock.OPEN)) {
                    waitForHomeAndGateClose(500)
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not open the fence gate; " +
                            "position=${amphibian.blockPosition()}, path=${amphibian.navigation.isInProgress}"
                    )
                } else {
                    helper.runAfterDelay(5) { waitForGateOpen(ticksLeft - 5) }
                }
            }

            helper.runAfterDelay(5) { waitForGateOpen(500) }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 300)
        fun wellAmphibianEscapesWhenMovementStallsAtFence(helper: GameTestHelper) {
            val level = helper.level
            val spawnPos = helper.absolutePos(BlockPos(4, 3, 4))
            val fencePos = spawnPos.offset(1, 0, 0)
            val seatPos = spawnPos.offset(4, 0, 0)
            for (x in spawnPos.x - 4..spawnPos.x + 8) {
                for (z in spawnPos.z - 2..spawnPos.z + 2) {
                    level.setBlock(BlockPos(x, spawnPos.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            for (x in spawnPos.x - 3..spawnPos.x + 7) {
                for (z in listOf(spawnPos.z - 1, spawnPos.z + 1)) {
                    val wallPos = BlockPos(x, spawnPos.y, z)
                    level.setBlock(wallPos, Blocks.STONE.defaultBlockState(), 3)
                    level.setBlock(wallPos.above(), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            level.setBlock(fencePos, Blocks.OAK_FENCE.defaultBlockState(), 3)
            level.setBlock(seatPos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            val seat = level.getBlockEntity(seatPos) as? MossSeatBlockEntity
                ?: error("Moss Seat block entity was not created")
            seat.setBait(ItemStack(Items.COD))

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPersistenceRequired()
            amphibian.yRot = -90.0f
            amphibian.setPos(spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
            check(level.addFreshEntity(amphibian))
            amphibian.forceHomeAt(seatPos)

            helper.runAfterDelay(110) {
                check(amphibian.blockPosition().x < spawnPos.x) {
                    "Well Amphibian did not retreat from the fence directly ahead; " +
                        "position=${amphibian.blockPosition()}, fence=$fencePos, bait=${seat.hasBait}"
                }
                check(seat.hasBait) { "Well Amphibian unexpectedly crossed the fence and ate the bait" }
                helper.succeed()
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 2000)
        fun mossSeatBaitForcesOneAmphibianToHome(helper: GameTestHelper) {
            val level = helper.level
            val origin = helper.absolutePos(BlockPos(2, 2, 2))
            for (x in origin.x + 1..origin.x + 4) {
                level.setBlock(BlockPos(x, origin.y - 1, origin.z), Blocks.STONE.defaultBlockState(), 3)
            }
            val seatPos = origin.offset(3, 0, 0)
            level.setBlock(seatPos, RunicWell.MOSS_SEAT.get().defaultBlockState(), 3)
            val seat = level.getBlockEntity(seatPos) as? MossSeatBlockEntity
                ?: error("Moss Seat block entity was not created")

            val amphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the Well Amphibian")
            amphibian.setPersistenceRequired()
            amphibian.setPos(origin.x + 2.5, origin.y.toDouble(), origin.z + 0.5)
            check(level.addFreshEntity(amphibian))

            val otherAmphibian = RunicWell.WELL_AMPHIBIAN.get().create(level)
                ?: error("Unable to create the second Well Amphibian")
            otherAmphibian.setPersistenceRequired()
            otherAmphibian.setPos(origin.x - 6.5, origin.y.toDouble(), origin.z + 0.5)
            check(level.addFreshEntity(otherAmphibian))

            val player = FakePlayerFactory.getMinecraft(level)
            val fish = ItemStack(Items.COD)
            player.setItemInHand(InteractionHand.MAIN_HAND, fish)
            val hit = BlockHitResult(Vec3.atCenterOf(seatPos), Direction.UP, seatPos, false)
            level.getBlockState(seatPos).useItemOn(fish, level, player, InteractionHand.MAIN_HAND, hit)

            check(seat.hasBait) { "Placing bait should leave it on the Moss Seat" }
            check(amphibian.isAssignedHomeSeat(seatPos)) {
                "The closest Well Amphibian was not assigned to the baited Moss Seat"
            }
            check(!otherAmphibian.isAssignedHomeSeat(seatPos)) {
                "More than one Well Amphibian was assigned to the baited Moss Seat"
            }

            fun waitForHome(ticksLeft: Int) {
                if (amphibian.isHomeAtSeat(seatPos)) {
                    helper.runAfterDelay(100) {
                        check(amphibian.isHomeAtSeat(seatPos)) {
                            "Well Amphibian did not remain on its Moss Seat in the HOME state; " +
                                "position=${amphibian.position()}, assigned=${amphibian.isAssignedHomeSeat(seatPos)}"
                        }
                        check(!seat.hasBait) { "Well Amphibian did not consume the bait on its Moss Seat" }
                        helper.succeed()
                    }
                } else if (ticksLeft <= 0) {
                    error(
                        "Well Amphibian did not reach the Moss Seat HOME position; " +
                            "position=${amphibian.blockPosition()}, seat=$seatPos, " +
                            "pos=${amphibian.position()}, nav=${amphibian.navigation.targetPos}, " +
                        "path=${amphibian.navigation.isInProgress}, assigned=${amphibian.isAssignedHomeSeat(seatPos)}, " +
                        amphibian.homeDebugState()
                    )
                } else {
                    helper.runAfterDelay(5) { waitForHome(ticksLeft - 5) }
                }
            }

            helper.runAfterDelay(5) { waitForHome(1800) }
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
            amphibian.setPersistenceRequired()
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
