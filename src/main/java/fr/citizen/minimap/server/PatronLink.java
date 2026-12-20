package fr.citizen.minimap.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lecture (seule) des bâtiments de Citizen Patron (world/citizenpatron/zones.json) :
 * chaque bâtiment est relié à une entreprise par son matricule, c'est la position la plus sûre.
 */
final class PatronLink {
    private PatronLink() {}

    record Batiment(String nom, String matricule, String entreprise, String dimension, int minX, int minZ, int maxX, int maxZ) {
        int centreX() { return Math.floorDiv(minX + maxX, 2); }
        int centreZ() { return Math.floorDiv(minZ + maxZ, 2); }
    }

    private static volatile String etat = "pas encore lu";

    static String etat() {
        return etat;
    }

    static List<Batiment> lire(MinecraftServer server) {
        Path f = server.getWorldPath(LevelResource.ROOT).resolve("citizenpatron").resolve("zones.json");
        List<Batiment> out = new ArrayList<>();
        if (!Files.exists(f)) {
            etat = "aucun bâtiment (Citizen Patron absent ou aucune zone créée)";
            return out;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            if (root instanceof JsonArray arr) {
                for (JsonElement e : arr) {
                    if (!(e instanceof JsonObject o) || !o.has("dimension") || !o.has("company")) continue;
                    out.add(new Batiment(str(o, "name"), str(o, "company"), str(o, "companyName"), str(o, "dimension"),
                            Math.min(num(o, "minX"), num(o, "maxX")), Math.min(num(o, "minZ"), num(o, "maxZ")),
                            Math.max(num(o, "minX"), num(o, "maxX")), Math.max(num(o, "minZ"), num(o, "maxZ"))));
                }
            }
            etat = out.size() + " bâtiment(s) Citizen Patron";
        } catch (Exception ex) {
            etat = "zones.json illisible : " + ex;
            CitizenMinimap.LOGGER.debug("Citizen Patron : {}", ex.toString());
        }
        return out;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static int num(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : 0;
    }
}
