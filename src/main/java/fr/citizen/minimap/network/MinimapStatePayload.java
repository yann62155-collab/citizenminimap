package fr.citizen.minimap.network;

import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Serveur -> client : affiche (zone non vide) ou retire (zone vide) la mini-carte,
 * avec la liste des entreprises à placer dessus.
 */
public record MinimapStatePayload(String zone, List<Marker> markers) implements CustomPacketPayload {

    /** emblem = code à 3 lettres de Citizen Economy (FOR, TAV, ACA...) ou vide. */
    public record Marker(String name, String emblem, int x, int z) {}

    public static MinimapStatePayload hidden() {
        return new MinimapStatePayload("", List.of());
    }

    public static final Type<MinimapStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CitizenMinimap.MODID, "state"));

    public static final StreamCodec<FriendlyByteBuf, MinimapStatePayload> CODEC =
            StreamCodec.of(MinimapStatePayload::write, MinimapStatePayload::read);

    private static void write(FriendlyByteBuf buf, MinimapStatePayload p) {
        buf.writeUtf(p.zone);
        buf.writeVarInt(p.markers.size());
        for (Marker m : p.markers) {
            buf.writeUtf(m.name);
            buf.writeUtf(m.emblem);
            buf.writeVarInt(m.x);
            buf.writeVarInt(m.z);
        }
    }

    private static MinimapStatePayload read(FriendlyByteBuf buf) {
        String zone = buf.readUtf();
        int n = buf.readVarInt();
        List<Marker> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Marker(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
        }
        return new MinimapStatePayload(zone, list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
