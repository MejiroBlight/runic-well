package mejiroblight.runicwell.mixin

import mejiroblight.runicwell.CaveEnderman
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.level.Level
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Redirect

@Mixin(EnderMan::class)
abstract class EnderManAmbientParticleMixin {
    @Redirect(
        method = ["aiStep"],
        at = At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
        )
    )
    private fun suppressCaveEndermanAmbientParticles(
        level: Level,
        particle: ParticleOptions,
        x: Double,
        y: Double,
        z: Double,
        xSpeed: Double,
        ySpeed: Double,
        zSpeed: Double
    ) {
        val enderman = this as Any as EnderMan
        if (enderman !is CaveEnderman || particle !== ParticleTypes.PORTAL) {
            level.addParticle(particle, x, y, z, xSpeed, ySpeed, zSpeed)
        }
    }
}
