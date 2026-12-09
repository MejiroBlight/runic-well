package mejiroblight.runicwell

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.neoforged.api.distmarker.Dist
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.ModContainer
import net.neoforged.fml.common.EventBusSubscriber
import net.neoforged.fml.common.Mod
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent
import net.neoforged.neoforge.client.event.EntityRenderersEvent
import mejiroblight.runicwell.well.WellScreen
import mejiroblight.runicwell.shadow.ShadowLanternScreen

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(
    value = RunicWell.MODID,
    dist = [Dist.CLIENT]
) // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = RunicWell.MODID, value = [Dist.CLIENT])
class RunicWellClient(container: ModContainer, modEventBus: IEventBus) {
    init {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint<IConfigScreenFactory?>(
            IConfigScreenFactory::class.java,
            IConfigScreenFactory { mod: ModContainer, parent: Screen -> ConfigurationScreen(mod, parent) })
        modEventBus.addListener<RegisterMenuScreensEvent> { event ->
            event.register(RunicWell.WELL_MENU.get(), ::WellScreen)
            event.register(RunicWell.SHADOW_LANTERN_MENU.get(), ::ShadowLanternScreen)
        }
        modEventBus.addListener<EntityRenderersEvent.RegisterRenderers> { event ->
            event.registerEntityRenderer(RunicWell.WELL_AMPHIBIAN.get(), ::WellAmphibianRenderer)
            event.registerEntityRenderer(RunicWell.CAVE_ENDERMAN.get(), ::CaveEndermanRenderer)
            event.registerBlockEntityRenderer(RunicWell.MOSS_SEAT_BLOCK_ENTITY.get(), ::MossSeatBlockEntityRenderer)
        }
    }

    companion object {
        @JvmStatic
        @SubscribeEvent
        fun onClientSetup(event: FMLClientSetupEvent?) {
            // Some client setup code
            RunicWell.LOGGER.info("HELLO FROM CLIENT SETUP")
            RunicWell.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().user.name)
        }
    }
}
