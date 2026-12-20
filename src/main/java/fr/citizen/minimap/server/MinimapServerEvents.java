package fr.citizen.minimap.server;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class MinimapServerEvents {
    private MinimapServerEvents() {}

    private static int ticks;

    @SubscribeEvent
    public static void starting(ServerStartingEvent event) {
        MinimapServer.start(event.getServer());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        MinimapServer.stop();
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        MinimapCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        // Deux fois par seconde : la carte apparaît / se retire presque aussitôt qu'on franchit la limite.
        if (++ticks % 10 == 0) MinimapServer.tick(event.getServer());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        MinimapServer.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) MinimapServer.forget(p.getUUID());
    }
}
