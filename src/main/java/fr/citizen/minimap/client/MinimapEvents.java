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

        /** /minimap taille <petite|moyenne|grande|64-192> : chaque joueur règle sa carte, enregistré sur son PC. */
        @SubscribeEvent
        public static void commands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("minimap")
                    .executes(c -> info())
                    .then(Commands.literal("taille")
                            .executes(c -> info())
                            .then(Commands.literal("petite").executes(c -> taille(72)))
                            .then(Commands.literal("moyenne").executes(c -> taille(MinimapSettings.DEFAUT)))
                            .then(Commands.literal("grande").executes(c -> taille(140)))
                            .then(Commands.literal("tresgrande").executes(c -> taille(MinimapSettings.MAX)))
                            .then(Commands.argument("pixels", IntegerArgumentType.integer(MinimapSettings.MIN, MinimapSettings.MAX))
                                    .executes(c -> taille(IntegerArgumentType.getInteger(c, "pixels"))))));
        }

        private static int taille(int t) {
            MinimapSettings.taille(t);
            message("Taille de la mini-carte : " + MinimapSettings.taille() + " (de "
                    + MinimapSettings.MIN + " à " + MinimapSettings.MAX + ").", ChatFormatting.GREEN);
            return 1;
        }

        private static int info() {
            message("Mini-carte : taille " + MinimapSettings.taille()
                    + ". /minimap taille petite | moyenne | grande | tresgrande | <" + MinimapSettings.MIN + "-" + MinimapSettings.MAX + ">",
                    ChatFormatting.GOLD);
            return 1;
        }

        private static void message(String s, ChatFormatting color) {
            if (Minecraft.getInstance().player != null)
                Minecraft.getInstance().player.displayClientMessage(Component.literal(s).withStyle(color), false);
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            MinimapClient.reset();
        }
    }
}
