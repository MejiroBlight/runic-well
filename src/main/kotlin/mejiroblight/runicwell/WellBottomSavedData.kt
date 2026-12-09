package mejiroblight.runicwell

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.saveddata.SavedData

class WellBottomSavedData : SavedData() {
    var caveGenerated: Boolean = false
        private set

    fun markCaveGenerated() {
        caveGenerated = true
        setDirty()
    }

    override fun save(tag: CompoundTag, registries: HolderLookup.Provider): CompoundTag {
        tag.putBoolean("cave_generated", caveGenerated)
        return tag
    }

    companion object {
        private val FACTORY = Factory(::WellBottomSavedData, ::load)

        fun get(level: ServerLevel): WellBottomSavedData =
            level.dataStorage.computeIfAbsent(FACTORY, "runicwell_well_bottom")

        private fun load(tag: CompoundTag, registries: HolderLookup.Provider): WellBottomSavedData =
            WellBottomSavedData().also { it.caveGenerated = tag.getBoolean("cave_generated") }
    }
}
