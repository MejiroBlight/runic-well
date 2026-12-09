package mejiroblight.runicwell

import net.minecraft.core.BlockPos
import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.world.Difficulty
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.SpawnEggItem
import net.minecraft.world.level.block.Blocks
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class CaveEndermanGameTests {
    companion object {
        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun caveEndermanHasRequestedSizeAndResistances(helper: GameTestHelper) {
            val enderman = RunicWell.CAVE_ENDERMAN.get().create(helper.level)
                ?: error("Unable to create the Cave Enderman")
            enderman.setNoAi(true)
            val pos = helper.absolutePos(BlockPos(2, 2, 2))
            enderman.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
            check(helper.level.addFreshEntity(enderman))

            check(kotlin.math.abs((enderman.boundingBox.maxY - enderman.boundingBox.minY) - 2.0) < 0.001) {
                "Cave Enderman should be two blocks tall"
            }
            check(!enderman.canBeAffected(net.minecraft.world.effect.MobEffectInstance(MobEffects.WITHER, 20))) {
                "Cave Enderman should resist Wither"
            }
            check(!enderman.canBeAffected(net.minecraft.world.effect.MobEffectInstance(MobEffects.BLINDNESS, 20))) {
                "Cave Enderman should resist Blindness"
            }
            check(enderman.isInvulnerableTo(helper.level.damageSources().drown())) {
                "Cave Enderman should not take water damage"
            }
            check(enderman.isInvulnerableTo(helper.level.damageSources().lava())) {
                "Cave Enderman should not take lava damage"
            }
            check(RunicWell.CAVE_ENDERMAN_SPAWN_EGG.get() is SpawnEggItem) {
                "Cave Enderman spawn egg was not registered"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 200)
        fun caveEndermanIsNeutralUntilAttacked(helper: GameTestHelper) {
            val level = helper.level
            val pos = helper.absolutePos(BlockPos(2, 2, 2))
            val enderman = RunicWell.CAVE_ENDERMAN.get().create(level)
                ?: error("Unable to create the Cave Enderman")
            enderman.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
            check(level.addFreshEntity(enderman))

            val player = FakePlayerFactory.getMinecraft(level)
            player.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 2.5)
            player.lookAt(EntityAnchorArgument.Anchor.EYES, enderman.eyePosition)
            check(level.addFreshEntity(player))

            helper.runAfterDelay(20) {
                check(enderman.target == null) { "Cave Enderman became hostile from eye contact alone" }
                enderman.hurt(level.damageSources().playerAttack(player), 1.0f)
                helper.runAfterDelay(5) {
                    check(enderman.target === player) { "Cave Enderman did not target a player that attacked it" }
                    helper.succeed()
                }
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun caveEndermanAttacksApplyWitherAndBlindnessAndItDoesNotDespawn(helper: GameTestHelper) {
            val level = helper.level
            val pos = helper.absolutePos(BlockPos(2, 2, 2))
            val enderman = RunicWell.CAVE_ENDERMAN.get().create(level)
                ?: error("Unable to create the Cave Enderman")
            enderman.setNoAi(true)
            enderman.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
            check(level.addFreshEntity(enderman))

            val target = EntityType.COW.create(level)
                ?: error("Unable to create the Cave Enderman attack test target")
            target.setPos(pos.x + 0.5, pos.y.toDouble(), pos.z + 1.5)
            check(level.addFreshEntity(target)) { "Unable to spawn the Cave Enderman attack test target" }
            check(enderman.doHurtTarget(target)) { "Cave Enderman attack did not hit its target" }
            check(target.getEffect(MobEffects.WITHER)?.amplifier == 1) {
                "Cave Enderman attack should apply Wither II"
            }
            check(target.hasEffect(MobEffects.BLINDNESS)) {
                "Cave Enderman attack should apply Blindness"
            }

            check(!enderman.removeWhenFarAway(Double.MAX_VALUE)) {
                "Cave Enderman should not naturally despawn"
            }
            val originalDifficulty = level.difficulty
            try {
                level.server.setDifficulty(Difficulty.PEACEFUL, true)
                enderman.checkDespawn()
                check(enderman.isAlive) { "Cave Enderman should not despawn in Peaceful difficulty" }
            } finally {
                level.server.setDifficulty(originalDifficulty, true)
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 200)
        fun caveEndermanTeleportsOutOfLiquid(helper: GameTestHelper) {
            val level = helper.level
            val origin = helper.absolutePos(BlockPos(2, 2, 2))
            for (x in origin.x - 16..origin.x + 16) {
                for (z in origin.z - 16..origin.z + 16) {
                    level.setBlock(BlockPos(x, origin.y - 1, z), Blocks.STONE.defaultBlockState(), 3)
                }
            }
            level.setBlock(origin, Blocks.WATER.defaultBlockState(), 3)
            val enderman = RunicWell.CAVE_ENDERMAN.get().create(level)
                ?: error("Unable to create the Cave Enderman")
            enderman.setPos(origin.x + 0.5, origin.y.toDouble(), origin.z + 0.5)
            check(level.addFreshEntity(enderman))
            val initialPosition = enderman.blockPosition()

            fun waitForTeleport(ticksLeft: Int) {
                if (enderman.blockPosition() != initialPosition) {
                    check(enderman.isAlive) { "Cave Enderman died while teleporting out of liquid" }
                    helper.succeed()
                } else if (ticksLeft <= 0) {
                    error("Cave Enderman did not teleport out of liquid")
                } else {
                    helper.runAfterDelay(5) { waitForTeleport(ticksLeft - 5) }
                }
            }
            helper.runAfterDelay(5) { waitForTeleport(100) }
        }
    }
}
