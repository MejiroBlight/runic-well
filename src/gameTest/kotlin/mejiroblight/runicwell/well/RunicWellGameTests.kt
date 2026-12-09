package mejiroblight.runicwell.well

import mejiroblight.runicwell.RunicWell
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.nbt.Tag
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.BarrelBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BarrelBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity
import net.minecraft.world.level.block.SlabBlock
import net.minecraft.world.level.block.state.properties.SlabType
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.level.BlockEvent
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class RunicWellGameTests {
    companion object {
        private val layers = arrayOf(
            arrayOf("_B_", "BBB", "_B_"),
            arrayOf("_B_", "BWB", "_B_"),
            arrayOf("LBL", "BXB", "LCR"),
            arrayOf("H_H", "HXH", "H_H"),
            arrayOf("FFF", "_N_", "FFF"),
            arrayOf("SSS", "SPS", "SSS")
        )

        private fun position(anchor: BlockPos, rotation: Int, layer: Int, row: Int, column: Int): BlockPos {
            val x = column - 1
            val z = row - 1
            return when (rotation) {
                1 -> anchor.offset(-z, layer, x)
                2 -> anchor.offset(-x, layer, -z)
                3 -> anchor.offset(z, layer, -x)
                else -> anchor.offset(x, layer, z)
            }
        }

        private fun build(helper: GameTestHelper, anchor: BlockPos, rotation: Int) {
            val level = helper.level
            for (row in 0..2) for (column in 0..2) {
                val pos = position(anchor, rotation, 0, row, column)
                level.getChunk(pos)
            }
            val blocks = mapOf(
                'B' to Blocks.STONE_BRICKS, 'W' to Blocks.WATER, 'L' to Blocks.OAK_LOG,
                'H' to Blocks.STONE_BRICK_WALL, 'F' to Blocks.OAK_FENCE,
                'C' to Blocks.CHISELED_STONE_BRICKS, 'R' to Blocks.BARREL,
                'N' to Blocks.CHAIN, 'S' to Blocks.OAK_SLAB, 'P' to Blocks.OAK_PLANKS,
                'X' to Blocks.AIR, '.' to Blocks.AIR, '_' to Blocks.AIR
            )
            for (layer in layers.indices) for (row in 0..2) for (column in 0..2) {
                val pos = position(anchor, rotation, layer, row, column)
                level.setBlock(pos, blocks.getValue(layers[layer][row][column]).defaultBlockState(), Block.UPDATE_ALL)
            }
        }

        private fun interact(helper: GameTestHelper, pos: BlockPos): PlayerInteractEvent.RightClickBlock {
            val player = FakePlayerFactory.getMinecraft(helper.level)
            player.abilities.instabuild = false
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.ECHO_SHARD, 2))
            val hit = BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)
            val event = PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit)
            NeoForge.EVENT_BUS.post(event)
            return event
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun activationAndBreak(helper: GameTestHelper) {
            val level = helper.level
            val anchor = helper.absolutePos(BlockPos(4, 4, 4))
            for (rotation in 0..3) {
                build(helper, anchor, rotation)
                val barrel = position(anchor, rotation, 2, 2, 2)
                val chiseled = position(anchor, rotation, 2, 2, 1)
                val gateway = position(anchor, rotation, 1, 1, 1)
                level.setBlock(barrel, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST), Block.UPDATE_ALL)
                (level.getBlockEntity(barrel) as BarrelBlockEntity).setItem(0, ItemStack(Items.DIAMOND, 3))
                val event = interact(helper, chiseled)
                check(event.isCanceled && event.itemStack.count == 1) { "Activation failed for rotation $rotation" }
                check(level.getBlockState(gateway).`is`(RunicWell.WELL_GATEWAY.get()))
                check(!(level.getBlockEntity(gateway) as TheEndGatewayBlockEntity).isSpawning)
                check(level.getBlockState(position(anchor, rotation, 2, 1, 1)).`is`(Blocks.BARRIER))
                check(level.getBlockState(position(anchor, rotation, 3, 1, 1)).`is`(Blocks.BARRIER))
                check(level.getBlockState(barrel).`is`(RunicWell.WELL_BARREL.get()))
                check(level.getBlockState(barrel).pistonPushReaction == PushReaction.BLOCK)
                val saved = WellSavedData.get(level).save(CompoundTag(), level.registryAccess())
                    .getList("wells", Tag.TAG_COMPOUND.toInt())
                check((0 until saved.size).any {
                    val entry = saved.getCompound(it)
                    NbtUtils.readBlockPos(entry, "anchor").orElse(null) == anchor &&
                        entry.getInt("rotation") == rotation &&
                        entry.getInt("barrel_facing") == Direction.EAST.get3DDataValue()
                }) { "Well data was not saved" }
                check(level.getEntitiesOfClass(ItemEntity::class.java, AABB(barrel).inflate(2.0))
                    .sumOf { if (it.item.`is`(Items.DIAMOND)) it.item.count else 0 } >= 3)

                val wildcard = position(anchor, rotation, 0, 0, 0)
                level.setBlock(wildcard, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL)
                val player = event.entity
                val ignored = BlockEvent.BreakEvent(level, wildcard, level.getBlockState(wildcard), player)
                NeoForge.EVENT_BUS.post(ignored)
                check(!ignored.isCanceled && level.getBlockState(gateway).`is`(RunicWell.WELL_GATEWAY.get()))

                val broken = BlockEvent.BreakEvent(level, chiseled, level.getBlockState(chiseled), player)
                NeoForge.EVENT_BUS.post(broken)
                check(!broken.isCanceled)
                check(level.getBlockState(gateway).`is`(Blocks.WATER))
                check(level.getBlockState(position(anchor, rotation, 2, 1, 1)).isAir)
                check(level.getBlockState(position(anchor, rotation, 3, 1, 1)).isAir)
                check(level.getBlockState(barrel).`is`(Blocks.BARREL))
                check(level.getBlockState(barrel).getValue(BarrelBlock.FACING) == Direction.EAST)
            }

            build(helper, anchor, 0)
            val chiseled = position(anchor, 0, 2, 2, 1)
            val barrel = position(anchor, 0, 2, 2, 2)
            val gateway = position(anchor, 0, 1, 1, 1)
            val slab = position(anchor, 0, 5, 0, 0)
            level.setBlock(slab, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), Block.UPDATE_ALL)
            val invalid = interact(helper, chiseled)
            check(!invalid.isCanceled && invalid.itemStack.count == 2)
            check(level.getBlockState(gateway).`is`(Blocks.WATER))
            level.setBlock(slab, Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL)
            val activation = interact(helper, chiseled)
            check(activation.isCanceled)
            val barrelBreak = BlockEvent.BreakEvent(level, barrel, level.getBlockState(barrel), activation.entity)
            NeoForge.EVENT_BUS.post(barrelBreak)
            check(barrelBreak.isCanceled && level.getBlockState(barrel).`is`(Blocks.BARREL))
            check(level.getBlockState(gateway).`is`(Blocks.WATER))

            check(interact(helper, chiseled).isCanceled)
            level.setBlock(chiseled, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
            helper.runAfterDelay(25) {
                check(level.getBlockState(gateway).`is`(Blocks.WATER))
                check(level.getBlockState(barrel).`is`(Blocks.BARREL))
                helper.succeed()
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun occupiedWellCannotActivate(helper: GameTestHelper) {
            val level = helper.level
            val anchor = helper.absolutePos(BlockPos(4, 4, 4))
            build(helper, anchor, 0)
            val chiseled = position(anchor, 0, 2, 2, 1)
            val cow = EntityType.COW.create(level) ?: error("Unable to create test cow")
            cow.setPos(anchor.x + 0.5, anchor.y + 2.0, anchor.z + 0.5)
            check(level.addFreshEntity(cow))
            val interaction = interact(helper, chiseled)
            check(interaction.isCanceled && interaction.itemStack.count == 2) {
                "Activation was allowed while a mob occupied the well"
            }
            check(level.getBlockState(position(anchor, 0, 1, 1, 1)).`is`(Blocks.WATER)) {
                "Gateway changed despite an occupying mob"
            }
            check(level.getBlockState(position(anchor, 0, 2, 1, 1)).isAir) {
                "Barrier appeared despite an occupying mob"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun shadowLanternDoesNotOpenOnBarrierBlocks(helper: GameTestHelper) {
            val level = helper.level
            val pos = helper.absolutePos(BlockPos(2, 2, 2))
            level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_ALL)
            val player = FakePlayerFactory.getMinecraft(level)
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(RunicWell.SHADOW_BANISHING_LANTERN.get()))
            val hit = BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)
            val event = PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit)

            NeoForge.EVENT_BUS.post(event)

            check(event.isCanceled && event.cancellationResult == InteractionResult.SUCCESS) {
                "Right-clicking a barrier with the Shadow-Banishing Lantern should be consumed"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 2600)
        fun gatewayStaysWithoutBeam(helper: GameTestHelper) {
            val level = helper.level
            val anchor = helper.absolutePos(BlockPos(4, 4, 4))
            build(helper, anchor, 0)
            val gateway = position(anchor, 0, 1, 1, 1)
            val chiseled = position(anchor, 0, 2, 2, 1)
            check(interact(helper, chiseled).isCanceled)
            val item = ItemEntity(level, gateway.x + 0.5, gateway.y + 0.5, gateway.z + 0.5,
                ItemStack(Items.DIAMOND))
            item.setNoGravity(true)
            check(level.addFreshEntity(item))
            helper.runAfterDelay(5) {
                check(!(level.getBlockEntity(gateway) as TheEndGatewayBlockEntity).isCoolingDown)
            }
            helper.runAfterDelay(2450) {
                val entity = level.getBlockEntity(gateway) as TheEndGatewayBlockEntity
                check(!entity.isSpawning && !entity.isCoolingDown)
                helper.succeed()
            }
        }

            @JvmStatic
            @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", batch = "processing", timeoutTicks = 100)
            fun processing(helper: GameTestHelper) {
                val level = helper.level
                val anchor = helper.absolutePos(BlockPos(4, 4, 4))
                build(helper, anchor, 0)
                val chiseled = position(anchor, 0, 2, 2, 1)
                val barrel = position(anchor, 0, 2, 2, 2)
                val event = interact(helper, chiseled)
                check(event.isCanceled)
                val well = level.getBlockEntity(barrel) as WellBlockEntity
                val recipe = ResourceLocation.fromNamespaceAndPath("runicwell", "example")
                val alternate = ResourceLocation.fromNamespaceAndPath("runicwell", "test_alternate")
                check(well.selectRecipe(recipe))
                check(well.getSlotsForFace(Direction.UP).contentEquals(intArrayOf(0, 1, 2, 3)))
                check(well.getSlotsForFace(Direction.DOWN).contentEquals(intArrayOf(4)))
                check(well.canPlaceItemThroughFace(1, ItemStack(Items.OAK_PLANKS), Direction.UP))
                check(!well.canPlaceItemThroughFace(0, ItemStack(Items.OAK_PLANKS), Direction.UP))
                check(!well.canPlaceItemThroughFace(1, ItemStack(Items.OAK_PLANKS), Direction.DOWN))
                check(well.canTakeItemThroughFace(4, ItemStack(Items.GOLD_INGOT), Direction.DOWN))
                check(!well.canTakeItemThroughFace(4, ItemStack(Items.GOLD_INGOT), Direction.UP))
                val wrongItem = HopperBlockEntity.addItem(null, well, ItemStack(Items.GOLD_INGOT), Direction.UP)
                check(wrongItem.count == 1 && well.inventory.getItem(0).isEmpty)
                val insertedPlanks = HopperBlockEntity.addItem(null, well,
                    ItemStack(Items.OAK_PLANKS), Direction.UP)
                check(insertedPlanks.isEmpty && well.inventory.getItem(1).`is`(Items.OAK_PLANKS))
                well.inventory.clearContent()
                val menu = WellMenu(1, event.entity.inventory, well)
                check(menu.uiSlot("input.0").mayPlace(ItemStack(Items.IRON_INGOT)))
                check(!menu.uiSlot("input.0").mayPlace(ItemStack(Items.GOLD_INGOT)))
                check(menu.uiSlot("input.1").mayPlace(ItemStack(Items.OAK_PLANKS)))
                check(!menu.uiSlot("input.2").mayPlace(ItemStack(Items.IRON_INGOT)))
                check(!menu.uiSlot("output").mayPlace(ItemStack(Items.GOLD_INGOT)))
                well.inventory.setItem(0, ItemStack(Items.IRON_INGOT, 4))
                well.inventory.setItem(1, ItemStack(Items.OAK_PLANKS, 2))
                repeat(50) { well.tick() }
                check(well.progress == 50)
                val saved = well.saveWithFullMetadata(level.registryAccess())
                val restored = BlockEntity.loadStatic(barrel, level.getBlockState(barrel), saved, level.registryAccess()) as WellBlockEntity
                check(restored.selectedId == recipe && restored.progress == 50 &&
                    restored.inventory.getItem(0).count == 4 && restored.inventory.getItem(1).count == 2)
                well.inventory.removeItem(1, 2)
                well.tick()
                check(well.progress == 0)
                well.inventory.setItem(1, ItemStack(Items.OAK_PLANKS, 2))
                repeat(400) { well.tick() }
                check(well.inventory.getItem(4).`is`(Items.GOLD_INGOT) && well.inventory.getItem(4).count == 2)
                check(well.inventory.getItem(0).isEmpty && well.inventory.getItem(1).isEmpty)

                well.inventory.setItem(0, ItemStack(Items.IRON_INGOT, 2))
                well.inventory.setItem(1, ItemStack(Items.OAK_PLANKS, 1))
                repeat(25) { well.tick() }
                well.inventory.setItem(4, ItemStack(Items.GOLD_INGOT, 64))
                repeat(5) { well.tick() }
                check(well.progress == 25)
                well.inventory.setItem(4, ItemStack(Items.GOLD_INGOT, 2))
                val before = level.getEntitiesOfClass(ItemEntity::class.java, AABB(barrel).inflate(2.0))
                    .sumOf { if (it.item.`is`(Items.IRON_INGOT)) it.item.count else 0 }
                check(well.selectRecipe(alternate))
                check(well.progress == 0 && well.inventory.getItem(0).isEmpty && well.inventory.getItem(1).isEmpty)
                val after = level.getEntitiesOfClass(ItemEntity::class.java, AABB(barrel).inflate(2.0))
                    .sumOf { if (it.item.`is`(Items.IRON_INGOT)) it.item.count else 0 }
                check(after == before + 2)
                check(!menu.uiSlot("input.0").mayPlace(ItemStack(Items.IRON_INGOT)))
                check(menu.uiSlot("input.0").mayPlace(ItemStack(Items.DIAMOND)))
                well.inventory.setItem(0, ItemStack(Items.DIAMOND, 1))
                val broken = BlockEvent.BreakEvent(level, chiseled, level.getBlockState(chiseled), event.entity)
                NeoForge.EVENT_BUS.post(broken)
                check(level.getBlockState(barrel).`is`(Blocks.BARREL))
                val drops = level.getEntitiesOfClass(ItemEntity::class.java, AABB(barrel).inflate(2.0))
                check(drops.any { it.item.`is`(Items.DIAMOND) })
                check(drops.any { it.item.`is`(Items.GOLD_INGOT) })
                helper.succeed()
            }

    }
}
