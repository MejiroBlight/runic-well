package mejiroblight.runicwell.shadow

import mejiroblight.runicwell.RunicWell
import mejiroblight.runicwell.WellBottomDimension
import com.mojang.serialization.JsonOps
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.world.entity.EntityType
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.dimension.LevelStem
import net.minecraft.resources.ResourceLocation
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.RegistryOps
import net.minecraft.world.level.levelgen.structure.BoundingBox
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool
import com.google.gson.JsonParser
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class ShadowFeaturesGameTests {
    companion object {
        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun shadowFluidDoesNotConvertToSource(helper: GameTestHelper) {
            val fluid = RunicWell.MELTING_SHADOW.get()
            check(fluid.defaultFluidState().isSource)
            check(!RunicWell.MELTING_SHADOW_TYPE.get().canConvertToSource(
                fluid.defaultFluidState(), helper.level, helper.absolutePos(BlockPos(1, 1, 1))
            )) { "Melting Shadow should not create source blocks" }
            val entity = EntityType.COW.create(helper.level) ?: error("Unable to create test entity")
            check(RunicWell.MELTING_SHADOW_TYPE.get().canSwim(entity)) {
                "Entities should be able to swim in Melting Shadow"
            }
            check(RunicWell.MELTING_SHADOW_BUCKET.get().content === fluid) {
                "The bucket must contain the source Melting Shadow fluid"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellBottomDimensionDefinitionIsValid(helper: GameTestHelper) {
            val server = helper.level.server
            val resource = server.resourceManager
                .getResource(ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "dimension/well_bottom.json"))
                .orElseThrow()
            val json = resource.openAsReader().use(JsonParser::parseReader)
            val stemResult = LevelStem.CODEC.parse(
                RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), json
            )
            check(stemResult.result().isPresent) {
                "Well Bottom dimension data is invalid: ${stemResult.error().map { it.message() }.orElse("unknown error")}"
            }
            val settings = json.asJsonObject.getAsJsonObject("generator").getAsJsonObject("settings")
            val layer = settings.getAsJsonArray("layers").single().asJsonObject
            check(layer.get("block").asString == "minecraft:bedrock" && layer.get("height").asInt == 128) {
                "Well Bottom should generate a bedrock-filled world"
            }

            val dimensionTypeResource = server.resourceManager
                .getResource(ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "dimension_type/well_bottom.json"))
                .orElseThrow()
            val dimensionType = dimensionTypeResource.openAsReader().use(JsonParser::parseReader).asJsonObject
            check(dimensionType.get("min_y").asInt == 0 &&
                dimensionType.get("height").asInt == 128 &&
                dimensionType.get("logical_height").asInt == 128
            ) {
                "Well Bottom must use an aligned engine height starting at Y=0"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellBottomInitializeCommandIsRegistered(helper: GameTestHelper) {
            val server = helper.level.server
            val command = server.commands.dispatcher.root
                .getChild("runicwell")
                ?.getChild("well_bottom")
                ?.getChild("initialize")
            check(command != null) { "The Well Bottom initialize command was not registered" }

            val pools = listOf(
                "village/plains/town_centers",
                "village/plains/streets",
                "village/plains/houses"
            )
            val poolRegistry = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)
            for (path in pools) {
                val poolKey = ResourceKey.create(
                    Registries.TEMPLATE_POOL,
                    ResourceLocation.withDefaultNamespace(path)
                )
                val pool = poolRegistry.getHolderOrThrow(poolKey).value()
                check(pool.getShuffledTemplates(helper.level.random).isNotEmpty()) {
                    "Missing or empty vanilla village jigsaw pool: $path"
                }
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellBottomJigsawExpandsAtCaveHeight(helper: GameTestHelper) {
            val village = WellBottomDimension.createJigsawVillageStart(helper.level)
            val pieces = village.pieces.map { it.toString() }
            check(pieces.any { it.contains("/houses/") }) {
                "The plains village jigsaw pool generated no houses inside the cave: $pieces"
            }
            check(pieces.any { it.contains("farm") }) {
                "The plains village jigsaw pool generated no farms inside the cave: $pieces"
            }
            check(pieces.any { it.contains("/streets/") }) {
                "The plains village jigsaw pool generated no roads inside the cave"
            }
            check(village.pieces.all {
                it.boundingBox.minY() >= 0 && it.boundingBox.maxY() < 128
            }) {
                "A village jigsaw piece was placed outside the Well Bottom height range"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellBottomVillageRoadsAreClearedOutsideCave(helper: GameTestHelper) {
            val inside = BlockPos(0, 108, 0)
            val outside = BlockPos(30, 127, 0)
            helper.level.setBlock(inside, Blocks.SPRUCE_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS)
            helper.level.setBlock(outside, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_CLIENTS)

            WellBottomDimension.restoreVillageBlocksOutsideCave(
                helper.level,
                BoundingBox(inside.x, inside.y, inside.z, outside.x, outside.y, outside.z)
            )
            WellBottomDimension.clearRoadsAboveCave(helper.level)

            check(helper.level.getBlockState(inside).`is`(Blocks.SPRUCE_PLANKS)) {
                "Cave cleanup removed a block inside the cave"
            }
            check(helper.level.getBlockState(outside).`is`(Blocks.BEDROCK)) {
                "Surface cleanup left a road above the cave"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun wellBottomJigsawRoadsFollowCaveHeight(helper: GameTestHelper) {
            for (x in -64..64) {
                for (z in -64..64) {
                    helper.level.setBlock(BlockPos(x, 127, z), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS)
                }
            }

            check(helper.level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0) == 128) {
                "The GameTest setup must have a bedrock world surface at Y=127"
            }
            val caveHeightLevel = WellBottomDimension.caveHeightWorldGenLevel(helper.level)
            check(caveHeightLevel.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0) == 108) {
                "The jigsaw placement view must expose the cave surface at Y=108"
            }

            WellBottomDimension.generateJigsawVillage(helper.level)
            val roadInsideCave = (100..124).any { y ->
                (-24..24).any { x ->
                    (-24..24).any { z ->
                        helper.level.getBlockState(BlockPos(x, y, z)).`is`(Blocks.DIRT_PATH)
                    }
                }
            }
            check(roadInsideCave) {
                "Vanilla jigsaw streets did not place dirt paths inside the cave"
            }
            check((-64..64).none { x ->
                (-64..64).any { z ->
                    helper.level.getBlockState(BlockPos(x, 127, z)).`is`(Blocks.DIRT_PATH)
                }
            }) {
                "A jigsaw street remained at the bedrock world surface"
            }
            helper.succeed()
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun shadowFluidAppliesContactEffects(helper: GameTestHelper) {
            val level = helper.level
            val pos = helper.absolutePos(BlockPos(4, 2, 4))
            level.setBlock(pos, RunicWell.MELTING_SHADOW_BLOCK.get()!!.defaultBlockState(), Block.UPDATE_ALL)
            val cow = EntityType.COW.create(level) ?: error("Unable to create test cow")
            cow.setNoAi(true)
            cow.setPos(pos.x + 0.5, pos.y + 0.1, pos.z + 0.5)
            check(level.addFreshEntity(cow))
            helper.runAfterDelay(5) {
                check(cow.hasEffect(MobEffects.BLINDNESS)) { "Melting Shadow did not apply Blindness" }
                check(cow.getEffect(MobEffects.WITHER)?.amplifier == 1) {
                    "Melting Shadow did not apply Wither II"
                }
                helper.succeed()
            }
        }

        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
        fun lanternConsumesOnlyConfiguredFuelAndRespectsCapacity(helper: GameTestHelper) {
            val player = FakePlayerFactory.getMinecraft(helper.level)
            val lantern = ItemStack(RunicWell.SHADOW_BANISHING_LANTERN.get())
            player.setItemInHand(InteractionHand.MAIN_HAND, lantern)
            val menu = ShadowLanternMenu(1, player.inventory, lantern, InteractionHand.MAIN_HAND)
            val fuelSlot = menu.slots[0]

            val invalid = fuelSlot.safeInsert(ItemStack(Items.DIAMOND), 1)
            check(invalid.count == 1 && ShadowBanishingLanternItem.light(lantern) == 0) {
                "Non-fuel items must not be consumed"
            }
            val torches = fuelSlot.safeInsert(ItemStack(Items.TORCH, 3), 3)
            check(torches.isEmpty && ShadowBanishingLanternItem.light(lantern) == 60) {
                "Default torch fuel should add 20 light per item"
            }

            ShadowBanishingLanternItem.addLight(lantern, 3530)
            val nearCapacity = fuelSlot.safeInsert(ItemStack(Items.GLOWSTONE_DUST, 3), 3)
            check(ShadowBanishingLanternItem.light(lantern) == ShadowBanishingLanternItem.MAX_LIGHT) {
                "Lantern light exceeded or failed to reach maximum capacity"
            }
            check(nearCapacity.count == 2 && !fuelSlot.mayPlace(ItemStack(Items.TORCH))) {
                "Fuel beyond capacity should be returned and further insertion disabled"
            }
            menu.removed(player)
            helper.succeed()
        }
    }
}
