package mejiroblight.runicwell.well

import mejiroblight.mejiro_core.multiblock.MultiblockPattern
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.saveddata.SavedData

class WellSavedData : SavedData() {
    data class Well(val candidate: MultiblockPattern.Candidate, val barrelFacing: Direction)

    private val wells = mutableMapOf<MultiblockPattern.Candidate, Well>()

    fun all(): Collection<Well> = wells.values.toList()

    fun get(candidate: MultiblockPattern.Candidate): Well? = wells[candidate]

    fun add(well: Well) {
        check(wells.putIfAbsent(well.candidate, well) == null)
        setDirty()
    }

    fun remove(candidate: MultiblockPattern.Candidate): Well? {
        val removed = wells.remove(candidate)
        if (removed != null) setDirty()
        return removed
    }

    override fun save(tag: CompoundTag, registries: HolderLookup.Provider): CompoundTag {
        val list = net.minecraft.nbt.ListTag()
        for (well in wells.values) {
            val entry = CompoundTag()
            entry.put("anchor", NbtUtils.writeBlockPos(well.candidate.anchor()))
            entry.putInt("rotation", well.candidate.rotation())
            entry.putInt("barrel_facing", well.barrelFacing.get3DDataValue())
            list.add(entry)
        }
        tag.put("wells", list)
        return tag
    }

    companion object {
        private val FACTORY = Factory(::WellSavedData, ::load)

        fun get(level: ServerLevel): WellSavedData =
            level.dataStorage.computeIfAbsent(FACTORY, "runicwell_mystic_wells")

        private fun load(tag: CompoundTag, registries: HolderLookup.Provider): WellSavedData {
            val data = WellSavedData()
            require(tag.contains("wells", Tag.TAG_LIST.toInt())) { "Missing Runic Well list" }
            val list = tag.getList("wells", Tag.TAG_COMPOUND.toInt())
            for (index in 0 until list.size) {
                val entry = list.getCompound(index)
                val anchor = NbtUtils.readBlockPos(entry, "anchor")
                    .orElseThrow { IllegalStateException("Missing Runic Well anchor") }
                require(entry.contains("rotation", Tag.TAG_INT.toInt()) &&
                    entry.contains("barrel_facing", Tag.TAG_INT.toInt())) {
                    "Missing Runic Well rotation or barrel facing at $anchor"
                }
                val rotation = entry.getInt("rotation")
                val facing = entry.getInt("barrel_facing")
                require(rotation in 0..3 && facing in 0..5) { "Invalid Runic Well data at $anchor" }
                val candidate = MultiblockPattern.Candidate(anchor, rotation)
                check(data.wells.put(candidate, Well(candidate, Direction.from3DDataValue(facing))) == null) {
                    "Duplicate Runic Well at $anchor"
                }
            }
            return data
        }
    }
}
