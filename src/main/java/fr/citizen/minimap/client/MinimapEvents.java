package fr.citizen.minimap.client;

import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

public final class MinimapEvents {
    private MinimapEvents() {}

    @EventBusSubscriber(modid = CitizenMinimap.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Mod {
        private Mod() {}

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent event) {
            event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(CitizenMinimap.MODID, "minimap"),
                    MinimapRenderer::render);
        }
    }

    @EventBusSubscriber(modid = CitizenMinimap.MODID, value = Dist.CLIENT)
    public static final class Game {
        private Game() {}

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            MinimapRenderer.tick();
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            MinimapClient.reset();
        }
    }
}
