package fr.citizen.minimap.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class MinimapNetwork {
    private MinimapNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // Optionnel : les joueurs sans le mod (console, Java vanilla) peuvent se connecter, ils n'ont juste pas de carte.
        PayloadRegistrar r = event.registrar("1").optional();
        // Lambda : la classe client n'est chargée que si le paquet arrive, donc jamais sur le serveur dédié.
        r.playToClient(MinimapStatePayload.TYPE, MinimapStatePayload.CODEC,
                (p, ctx) -> fr.citizen.minimap.client.MinimapClient.receive(p));
    }
}
