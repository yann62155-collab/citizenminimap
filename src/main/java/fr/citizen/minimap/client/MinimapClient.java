package fr.citizen.minimap.client;

import fr.citizen.minimap.network.MinimapStatePayload;

import java.util.List;

/** État reçu du serveur. Séparé du rendu pour que le handler réseau reste minuscule. */
public final class MinimapClient {
    private MinimapClient() {}

    static volatile String zone = "";
    static volatile List<MinimapStatePayload.Marker> markers = List.of();

    public static void receive(MinimapStatePayload p) {
        markers = List.copyOf(p.markers());
        zone = p.zone();
    }

    static boolean active() {
        return !zone.isEmpty();
    }

    static void reset() {
        zone = "";
        markers = List.of();
        MinimapRenderer.reset();
    }
}
