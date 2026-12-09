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
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.world.food.FoodProperties
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.material.Fluid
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
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent
import net.neoforged.neoforge.event.server.ServerStartingEvent
import net.neoforged.neoforge.registries.DeferredBlock
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredItem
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
        modEventBus.addListener(SelectWellRecipe::register)
        RunicWellStructure.register()

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (RunicWell) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this)

        // Register the item to a creative tab
        modEventBus.addListener<BuildCreativeModeTabContentsEvent?> { event: BuildCreativeModeTabContentsEvent? ->
            this.addCreative(
                event!!
            )
        }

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

    // Add the example block item to the building blocks tab
    private fun addCreative(event: BuildCreativeModeTabContentsEvent) {
        if (event.tabKey === CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(EXAMPLE_BLOCK_ITEM)
        }
        if (event.tabKey === CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(MELTING_SHADOW_BUCKET)
            event.accept(SHADOW_BANISHING_LANTERN)
        }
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

        // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "runicwell" namespace
        @JvmField
        val CREATIVE_MODE_TABS: DeferredRegister<CreativeModeTab> = DeferredRegister.create<CreativeModeTab>(
            Registries.CREATIVE_MODE_TAB, MODID
        )

        // Creates a new Block with the id "runicwell:example_block", combining the namespace and path
        @JvmField
        val EXAMPLE_BLOCK: DeferredBlock<Block?> =
            BLOCKS.registerSimpleBlock("example_block", BlockBehaviour.Properties.of().mapColor(MapColor.STONE))

        // Creates a new BlockItem with the id "runicwell:example_block", combining the namespace and path
        @JvmField
        val EXAMPLE_BLOCK_ITEM: DeferredItem<BlockItem?> = ITEMS.registerSimpleBlockItem("example_block", EXAMPLE_BLOCK)

        // Creates a new food item with the id "runicwell:example_item", nutrition 1 and saturation 2
        @JvmField
        val EXAMPLE_ITEM: DeferredItem<Item> = ITEMS.registerSimpleItem(
            "example_item", Item.Properties().food(
                FoodProperties.Builder()
                    .alwaysEdible().nutrition(1).saturationModifier(2f).build()
            )
        )

        // Creates a creative tab with the id "runicwell:example_tab" for the example item, that is placed after the combat tab
        val EXAMPLE_TAB: DeferredHolder<CreativeModeTab, CreativeModeTab> =
            CREATIVE_MODE_TABS.register("example_tab", Supplier {
                CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.$MODID")) //The language key for the title of your CreativeModeTab
                    .withTabsBefore(CreativeModeTabs.COMBAT)
                    .icon { EXAMPLE_ITEM.get().defaultInstance }
                    .displayItems { _: ItemDisplayParameters?, output: CreativeModeTab.Output ->
                        output.accept(
                            EXAMPLE_ITEM.get()
                        ) // Add the example item to the tab. For your own tabs, this method is preferred over the event
                    }.build()
            })
    }
}
