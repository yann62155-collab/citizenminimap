package fr.citizen.minimap.client;

import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;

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

        /** /minimap : ouvre les réglages. /minimap taille <...> reste possible pour aller vite. */
        @SubscribeEvent
        public static void commands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("minimap")
                    .executes(c -> ouvrir())
                    .then(Commands.literal("reglages").executes(c -> ouvrir()))
                    .then(Commands.literal("taille")
                            .executes(c -> ouvrir())
                            .then(Commands.literal("petite").executes(c -> taille(72)))
                            .then(Commands.literal("moyenne").executes(c -> taille(96)))
                            .then(Commands.literal("grande").executes(c -> taille(140)))
                            .then(Commands.literal("tresgrande").executes(c -> taille(MinimapSettings.TAILLE_MAX)))
                            .then(Commands.argument("pixels", IntegerArgumentType.integer(MinimapSettings.TAILLE_MIN, MinimapSettings.TAILLE_MAX))
                                    .executes(c -> taille(IntegerArgumentType.getInteger(c, "pixels"))))));
        }

        private static int ouvrir() {
            Minecraft mc = Minecraft.getInstance();
            mc.tell(() -> mc.setScreen(new MinimapSettingsScreen(null)));
            return 1;
        }

        private static int taille(int t) {
            MinimapSettings.taille(t);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) mc.player.displayClientMessage(Component.literal("Taille de la mini-carte : "
                    + MinimapSettings.taille() + " px").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        /** Bouton « Mini-carte... » dans le menu Options du jeu. */
        @SubscribeEvent
        public static void options(ScreenEvent.Init.Post event) {
            if (!(event.getScreen() instanceof OptionsScreen screen)) return;
            event.addListener(Button.builder(Component.literal("Mini-carte..."),
                            b -> Minecraft.getInstance().setScreen(new MinimapSettingsScreen(screen)))
                    .bounds(6, 6, 90, 20).build());
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            MinimapClient.reset();
        }
    }
}
