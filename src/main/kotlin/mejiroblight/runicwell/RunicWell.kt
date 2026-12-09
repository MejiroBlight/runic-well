package mejiroblight.runicwell

import com.mojang.logging.LogUtils
import mejiroblight.runicwell.well.RunicWellStructure
import mejiroblight.runicwell.well.WellBarrelBlock
import mejiroblight.runicwell.well.WellBlockEntity
import mejiroblight.runicwell.well.WellGatewayBlock
import mejiroblight.runicwell.well.WellMenu
import mejiroblight.runicwell.well.WellRecipe
import mejiroblight.runicwell.well.SelectWellRecipe
import mejiroblight.runicwell.shadow.LanternFuelRecipe
import mejiroblight.runicwell.shadow.ShadowBanishingLanternItem
import mejiroblight.runicwell.shadow.ShadowFlowing
import mejiroblight.runicwell.shadow.ShadowFluidType
import mejiroblight.runicwell.shadow.ShadowLanternMenu
import mejiroblight.runicwell.shadow.ShadowLiquidBlock
import mejiroblight.runicwell.shadow.ShadowSource
import mejiroblight.runicwell.shadow.ShadowFluidEffects
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.network.chat.Component
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.Item
import net.minecraft.world.item.SpawnEggItem
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.entity.animal.axolotl.Axolotl
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.item.crafting.RecipeType
import net.neoforged.neoforge.fluids.FluidType
import net.neoforged.neoforge.fluids.BaseFlowingFluid
import net.minecraft.resources.ResourceLocation
import net.neoforged.bus.api.IEventBus
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.ModContainer
import net.neoforged.fml.common.Mod
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.server.ServerStartingEvent
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent
import net.neoforged.neoforge.registries.DeferredBlock
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister
import net.neoforged.neoforge.registries.NeoForgeRegistries
import net.neoforged.neoforge.network.IContainerFactory
import org.slf4j.Logger
import java.util.function.Consumer
import java.util.function.Supplier

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(RunicWell.MODID)
class RunicWell(modEventBus: IEventBus, modContainer: ModContainer) {
    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    init {
        // Register the commonSetup method for modloading
        modEventBus.addListener<FMLCommonSetupEvent?> { event: FMLCommonSetupEvent? -> this.commonSetup(event) }

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus)
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus)
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus)
        BLOCK_ENTITIES.register(modEventBus)
        MENUS.register(modEventBus)
        RECIPE_TYPES.register(modEventBus)
        RECIPE_SERIALIZERS.register(modEventBus)
        FLUID_TYPES.register(modEventBus)
        FLUIDS.register(modEventBus)
        ENTITY_TYPES.register(modEventBus)
        modEventBus.addListener<EntityAttributeCreationEvent> { event ->
            event.put(WELL_AMPHIBIAN.get(), Axolotl.createAttributes().build())
            event.put(CAVE_ENDERMAN.get(), EnderMan.createAttributes().build())
        }
        modEventBus.addListener(SelectWellRecipe::register)
        RunicWellStructure.register()
        WellBottomDimension.register()
        ShadowFluidEffects.register()

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (RunicWell) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this)

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC)
    }

    private fun commonSetup(event: FMLCommonSetupEvent?) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP")

        if (Config.LOG_DIRT_BLOCK.asBoolean) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT))
        }

        LOGGER.info("{}{}", Config.MAGIC_NUMBER_INTRODUCTION.get(), Config.MAGIC_NUMBER.asInt)

        Config.ITEM_STRINGS.get().forEach { item: String? -> LOGGER.info("ITEM >> {}", item) }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    fun onServerStarting(event: ServerStartingEvent?) {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting")
    }

    companion object {
        // Define mod id in a common place for everything to reference
        const val MODID: String = "runicwell"
        val WELL_BOTTOM_DIMENSION: ResourceKey<Level> = ResourceKey.create(
            Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(MODID, "well_bottom")
        )

        // Directly reference a slf4j logger
        @JvmField
        val LOGGER: Logger = LogUtils.getLogger()

        // Create a Deferred Register to hold Blocks which will all be registered under the "runicwell" namespace
        @JvmField
        val BLOCKS: DeferredRegister.Blocks = DeferredRegister.createBlocks(MODID)

        val WELL_BARREL = BLOCKS.register("well_barrel", Supplier {
            WellBarrelBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.BARREL).pushReaction(PushReaction.BLOCK))
        })
        val WELL_GATEWAY = BLOCKS.register("well_gateway", Supplier {
            WellGatewayBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.END_GATEWAY))
        })
        val MELTING_SHADOW_BLOCK: DeferredBlock<LiquidBlock?> = BLOCKS.register("melting_shadow", Supplier {
            ShadowLiquidBlock(MELTING_SHADOW.get(), BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_BLUE).noCollission().replaceable().strength(100.0f)
                .pushReaction(PushReaction.DESTROY))
        })
        val MOSS_SEAT = BLOCKS.register("moss_seat", Supplier {
            MossSeatBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.MOSS_CARPET).noOcclusion())
        })

        private val FLUID_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, MODID)
        private val FLUIDS = DeferredRegister.create(Registries.FLUID, MODID)
        val MELTING_SHADOW_TYPE = FLUID_TYPES.register("melting_shadow", Supplier { ShadowFluidType() })
        val MELTING_SHADOW: DeferredHolder<Fluid, BaseFlowingFluid> =
            FLUIDS.register("melting_shadow", Supplier<BaseFlowingFluid> {
            ShadowSource(shadowFluidProperties())
        })
        val FLOWING_MELTING_SHADOW: DeferredHolder<Fluid, BaseFlowingFluid> =
            FLUIDS.register("flowing_melting_shadow", Supplier<BaseFlowingFluid> {
            ShadowFlowing(shadowFluidProperties())
        })

        private fun shadowFluidProperties() = BaseFlowingFluid.Properties(
            Supplier<FluidType> { MELTING_SHADOW_TYPE.get() },
            Supplier<Fluid> { MELTING_SHADOW.get() },
            Supplier<Fluid> { FLOWING_MELTING_SHADOW.get() }
        ).bucket(Supplier { MELTING_SHADOW_BUCKET.get() })
            .block(Supplier { MELTING_SHADOW_BLOCK.get() })
            .slopeFindDistance(2)
            .levelDecreasePerBlock(2)
            .tickRate(40)

        private val BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID)
        val WELL_BLOCK_ENTITY = BLOCK_ENTITIES.register("well_barrel", Supplier {
            BlockEntityType.Builder.of(::WellBlockEntity, WELL_BARREL.get()).build(null)
        })
        val MOSS_SEAT_BLOCK_ENTITY = BLOCK_ENTITIES.register("moss_seat", Supplier {
            BlockEntityType.Builder.of(::MossSeatBlockEntity, MOSS_SEAT.get()).build(null)
        })

        private val MENUS = DeferredRegister.create(Registries.MENU, MODID)
        val WELL_MENU = MENUS.register("well", Supplier {
            MenuType(IContainerFactory(::WellMenu), net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS)
        })
        val SHADOW_LANTERN_MENU = MENUS.register("shadow_lantern", Supplier {
            MenuType(IContainerFactory(::ShadowLanternMenu), net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS)
        })

        private val RECIPE_TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, MODID)
        val WELL_RECIPE_TYPE = RECIPE_TYPES.register("well", Supplier {
            RecipeType.simple<WellRecipe>(ResourceLocation.fromNamespaceAndPath(MODID, "well"))
        })
        val LANTERN_FUEL_TYPE = RECIPE_TYPES.register("lantern_fuel", Supplier {
            RecipeType.simple<LanternFuelRecipe>(ResourceLocation.fromNamespaceAndPath(MODID, "lantern_fuel"))
        })
        private val RECIPE_SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, MODID)
        val WELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register("well", Supplier<RecipeSerializer<WellRecipe>> {
            WellRecipe.Serializer
        })
        val LANTERN_FUEL_SERIALIZER = RECIPE_SERIALIZERS.register("lantern_fuel",
            Supplier<RecipeSerializer<LanternFuelRecipe>> { LanternFuelRecipe.Serializer })

        // Create a Deferred Register to hold Items which will all be registered under the "runicwell" namespace
        @JvmField
        val ITEMS: DeferredRegister.Items = DeferredRegister.createItems(MODID)
        val MELTING_SHADOW_BUCKET = ITEMS.register("melting_shadow_bucket", Supplier {
            BucketItem(MELTING_SHADOW.get(), Item.Properties().stacksTo(1))
        })
        val SHADOW_BANISHING_LANTERN = ITEMS.register("shadow_banishing_lantern", Supplier {
            ShadowBanishingLanternItem(Item.Properties().stacksTo(1))
        })
        val WELL_AMPHIBIAN_SPAWN_EGG = ITEMS.register("well_amphibian_spawn_egg", Supplier {
            SpawnEggItem(WELL_AMPHIBIAN.get(), 0xD6E8F0, 0x83BBDD, Item.Properties())
        })
        val CAVE_ENDERMAN_SPAWN_EGG = ITEMS.register("cave_enderman_spawn_egg", Supplier {
            SpawnEggItem(CAVE_ENDERMAN.get(), 0xD8E9F5, 0x527FA8, Item.Properties())
        })
        val MOSS_SEAT_ITEM = ITEMS.register("moss_seat", Supplier {
            BlockItem(MOSS_SEAT.get(), Item.Properties())
        })

        private val ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID)
        val WELL_AMPHIBIAN = ENTITY_TYPES.register("well_amphibian", Supplier {
            EntityType.Builder.of(::WellAmphibian, MobCategory.AXOLOTLS)
                .sized(0.75f, 0.42f)
                .clientTrackingRange(10)
                .build("$MODID:well_amphibian")
        })
        val CAVE_ENDERMAN = ENTITY_TYPES.register("cave_enderman", Supplier {
            EntityType.Builder.of(::CaveEnderman, MobCategory.MONSTER)
                .sized(0.6f, 2.0f)
                .clientTrackingRange(10)
                .build("$MODID:cave_enderman")
        })

        // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "runicwell" namespace
        @JvmField
        val CREATIVE_MODE_TABS: DeferredRegister<CreativeModeTab> = DeferredRegister.create<CreativeModeTab>(
            Registries.CREATIVE_MODE_TAB, MODID
        )

        val RUNIC_WELL_TAB: DeferredHolder<CreativeModeTab, CreativeModeTab> =
            CREATIVE_MODE_TABS.register("runicwell", Supplier {
                CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.$MODID"))
                    .icon { SHADOW_BANISHING_LANTERN.get().defaultInstance }
                    .displayItems { _, output: CreativeModeTab.Output ->
                        output.accept(MELTING_SHADOW_BUCKET.get())
                        output.accept(SHADOW_BANISHING_LANTERN.get())
                        output.accept(WELL_AMPHIBIAN_SPAWN_EGG.get())
                        output.accept(CAVE_ENDERMAN_SPAWN_EGG.get())
                        output.accept(MOSS_SEAT_ITEM.get())
                    }
                    .build()
            })
    }
}
