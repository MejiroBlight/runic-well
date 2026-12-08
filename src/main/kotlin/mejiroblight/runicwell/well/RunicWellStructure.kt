package mejiroblight.runicwell.well

import mejiroblight.mejiro_core.multiblock.MultiblockPattern
import mejiroblight.runicwell.RunicWell
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.BlockTags
import net.minecraft.world.InteractionResult
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BarrelBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.SlabBlock
import net.minecraft.world.level.block.state.properties.SlabType
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.level.LevelEvent

object RunicWellStructure {
    private val activationItems = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "activation_items"))
    private val layers = arrayOf(
        arrayOf(arrayOf("_", "B", "_"), arrayOf("B", "B", "B"), arrayOf("_", "B", "_")),
        arrayOf(arrayOf("_", "B", "_"), arrayOf("B", "WA", "B"), arrayOf("_", "B", "_")),
        arrayOf(arrayOf("L", "B", "L"), arrayOf("B", "", "B"), arrayOf("L", "CB", "BR")),
        arrayOf(arrayOf("W", "_", "W"), arrayOf("W", "", "W"), arrayOf("W", "_", "W")),
        arrayOf(arrayOf("F", "F", "F"), arrayOf("_", "C", "_"), arrayOf("F", "F", "F")),
        arrayOf(arrayOf("S", "S", "S"), arrayOf("S", "P", "S"), arrayOf("S", "S", "S"))
    )

    private val pattern = MultiblockPattern(layers, 1, 1, mapOf(
        "_" to MultiblockPattern.CellMatcher { _, _ -> true },
        "B" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(Blocks.STONE_BRICKS) },
        "WA" to MultiblockPattern.CellMatcher { state, active ->
            state.`is`(if (active) Blocks.END_GATEWAY else Blocks.WATER)
        },
        "L" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(BlockTags.LOGS) },
        "W" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(Blocks.STONE_BRICK_WALL) },
        "F" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(BlockTags.WOODEN_FENCES) },
        "CB" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(Blocks.CHISELED_STONE_BRICKS) },
        "C" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(Blocks.CHAIN) },
        "S" to MultiblockPattern.CellMatcher { state, _ ->
            state.`is`(BlockTags.WOODEN_SLABS) && state.hasProperty(SlabBlock.TYPE) &&
                state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM
        },
        "P" to MultiblockPattern.CellMatcher { state, _ -> state.`is`(BlockTags.PLANKS) },
        "BR" to MultiblockPattern.CellMatcher { state, active ->
            state.`is`(if (active) RunicWell.WELL_BARREL.get() else Blocks.BARREL)
        }
    ))

    fun register() {
        pattern.registerHandlers(::onBlockBroken, { it.`is`(RunicWell.WELL_BARREL.get()) }, ::onInvalidated)
        NeoForge.EVENT_BUS.addListener(::onLevelLoad)
        NeoForge.EVENT_BUS.addListener(::onInteract)
    }

    private fun onLevelLoad(event: LevelEvent.Load) {
        val level = event.level as? ServerLevel ?: return
        WellSavedData.get(level).all().forEach {
            pattern.track(level, it.candidate.anchor(), it.candidate.rotation())
        }
    }

    private fun onInteract(event: PlayerInteractEvent.RightClickBlock) {
        val level = event.level as? ServerLevel ?: return
        if (!event.itemStack.`is`(activationItems) ||
            !level.getBlockState(event.pos).`is`(Blocks.CHISELED_STONE_BRICKS)
        ) return
        if (level.dimension() == Level.END) {
            event.entity.displayClientMessage(Component.translatable("message.runicwell.well_not_in_end"), true)
            event.cancellationResult = InteractionResult.SUCCESS
            event.isCanceled = true
            return
        }

        for (rotation in 0..3) {
            val anchor = pattern.getAnchor(event.pos, rotation, 2, 2, 1)
            val candidate = MultiblockPattern.Candidate(anchor, rotation)
            if (!isLoaded(level, candidate) || !pattern.matches(level, anchor, rotation)) continue
            val barrelPos = position(candidate, 2, 2, 2)
            val barrelState = level.getBlockState(barrelPos)
            val facing = barrelState.getValue(BarrelBlock.FACING)
            WellSavedData.get(level).add(WellSavedData.Well(candidate, facing))
            level.setBlock(barrelPos, RunicWell.WELL_BARREL.get().defaultBlockState()
                .setValue(BarrelBlock.FACING, facing), Block.UPDATE_ALL)
            level.setBlock(position(candidate, 1, 1, 1), Blocks.END_GATEWAY.defaultBlockState(), Block.UPDATE_ALL)
            pattern.track(level, anchor, rotation)
            if (!event.entity.abilities.instabuild) event.itemStack.shrink(1)
            event.cancellationResult = InteractionResult.SUCCESS
            event.isCanceled = true
            return
        }
    }

    private fun onBlockBroken(
        level: Level, pos: BlockPos, state: net.minecraft.world.level.block.state.BlockState,
        candidate: MultiblockPattern.Candidate
    ): Boolean {
        val server = level as? ServerLevel ?: return false
        if (!isRequiredPosition(candidate, pos) || !isLoaded(server, candidate)) return false
        return deactivate(server, candidate)
    }

    private fun onInvalidated(level: Level, candidate: MultiblockPattern.Candidate): Boolean {
        val server = level as? ServerLevel ?: return false
        deactivate(server, candidate)
        return false
    }

    private fun deactivate(level: ServerLevel, candidate: MultiblockPattern.Candidate): Boolean {
        val well = WellSavedData.get(level).remove(candidate) ?: return false
        val gatewayPos = position(candidate, 1, 1, 1)
        if (level.getBlockState(gatewayPos).`is`(Blocks.END_GATEWAY)) {
            level.setBlock(gatewayPos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL)
        }
        val barrelPos = position(candidate, 2, 2, 2)
        if (level.getBlockState(barrelPos).`is`(RunicWell.WELL_BARREL.get())) {
            level.setBlock(barrelPos, Blocks.BARREL.defaultBlockState()
                .setValue(BarrelBlock.FACING, well.barrelFacing), Block.UPDATE_ALL)
        }
        return true
    }

    private fun position(candidate: MultiblockPattern.Candidate, layer: Int, row: Int, column: Int): BlockPos =
        pattern.getPosition(candidate.anchor(), candidate.rotation(), layer, row, column)

    private fun isRequiredPosition(candidate: MultiblockPattern.Candidate, pos: BlockPos): Boolean {
        for (layer in layers.indices) for (row in 0..2) for (column in 0..2) {
            if (layers[layer][row][column] != "_" && position(candidate, layer, row, column) == pos) return true
        }
        return false
    }

    private fun isLoaded(level: ServerLevel, candidate: MultiblockPattern.Candidate): Boolean {
        for (row in 0..2) for (column in 0..2) {
            val pos = position(candidate, 0, row, column)
            if (!level.chunkSource.hasChunk(pos.x shr 4, pos.z shr 4)) return false
        }
        return true
    }
}
