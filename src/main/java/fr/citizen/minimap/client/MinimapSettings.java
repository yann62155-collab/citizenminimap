package fr.citizen.minimap.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import fr.citizen.minimap.CitizenMinimap;
import net.neoforged.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Réglages du joueur (sur son PC) : config/citizenminimap-client.json. */
final class MinimapSettings {
    private MinimapSettings() {}

    static final int MIN = 64, MAX = 192, DEFAUT = 96;
    private static int taille = -1;

    static int taille() {
        if (taille < 0) load();
        return taille;
    }

    static void taille(int t) {
        taille = Math.max(MIN, Math.min(MAX, t));
        save();
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("citizenminimap-client.json");
    }

    private static void load() {
        taille = DEFAUT;
        Path f = file();
        if (!Files.exists(f)) return;
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            JsonObject o = new Gson().fromJson(r, JsonObject.class);
            if (o != null && o.has("taille")) taille = Math.max(MIN, Math.min(MAX, o.get("taille").getAsInt()));
        } catch (Exception e) {
            CitizenMinimap.LOGGER.warn("citizenminimap-client.json illisible, taille par défaut");
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        o.addProperty("taille", taille);
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                new Gson().toJson(o, w);
            }
        } catch (Exception e) {
            CitizenMinimap.LOGGER.warn("Impossible d'enregistrer la taille de la mini-carte", e);
        }
    }
}
