package mejiroblight.runicwell

import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.damagesource.DamageTypes
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.entity.monster.Endermite
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.level.Level

class CaveEnderman(type: EntityType<out CaveEnderman>, level: Level) : EnderMan(type, level) {
    private var liquidTeleportCooldown = 0

    init {
        targetSelector.availableGoals.toList().forEach { wrappedGoal ->
            val goal = wrappedGoal.goal
            if (goal !is HurtByTargetGoal) targetSelector.removeGoal(goal)
        }
        targetSelector.addGoal(3, NearestAttackableTargetGoal(this, Endermite::class.java, true))
    }

    override fun isSensitiveToWater(): Boolean = false

    override fun isInvulnerableTo(source: DamageSource): Boolean =
        source.`is`(DamageTypes.DROWN) ||
            source.`is`(DamageTypes.LAVA) ||
            super.isInvulnerableTo(source)

    override fun removeWhenFarAway(distanceToClosestPlayer: Double): Boolean = false

    override fun shouldDespawnInPeaceful(): Boolean = false

    override fun canBeAffected(effectInstance: MobEffectInstance): Boolean =
        !effectInstance.`is`(MobEffects.WITHER) &&
            !effectInstance.`is`(MobEffects.BLINDNESS) &&
            super.canBeAffected(effectInstance)

    override fun doHurtTarget(target: Entity): Boolean {
        val hit = super.doHurtTarget(target)
        if (hit && target is LivingEntity) {
            target.addEffect(MobEffectInstance(MobEffects.WITHER, ATTACK_EFFECT_DURATION, 1))
            target.addEffect(MobEffectInstance(MobEffects.BLINDNESS, ATTACK_EFFECT_DURATION))
        }
        return hit
    }

    override fun customServerAiStep() {
        super.customServerAiStep()
        if (liquidTeleportCooldown > 0) {
            liquidTeleportCooldown--
            return
        }
        if (!isTouchingLiquid()) return

        liquidTeleportCooldown = LIQUID_TELEPORT_COOLDOWN
        repeat(TELEPORT_ATTEMPTS) {
            val targetX = x + (random.nextDouble() - 0.5) * TELEPORT_HORIZONTAL_RANGE
            val targetY = y + random.nextInt(TELEPORT_VERTICAL_RANGE)
            val targetZ = z + (random.nextDouble() - 0.5) * TELEPORT_HORIZONTAL_RANGE
            if (randomTeleport(targetX, targetY, targetZ, true)) return
        }
    }

    private fun isTouchingLiquid(): Boolean = level().containsAnyLiquid(boundingBox)

    companion object {
        private const val LIQUID_TELEPORT_COOLDOWN = 10
        private const val TELEPORT_ATTEMPTS = 16
        private const val TELEPORT_HORIZONTAL_RANGE = 8.0
        private const val TELEPORT_VERTICAL_RANGE = 4
        private const val ATTACK_EFFECT_DURATION = 200
    }
}
