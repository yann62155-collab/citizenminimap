package fr.citizen.minimap.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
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

    static final int TAILLE_MIN = 64, TAILLE_MAX = 192;
    static final int ZOOM_MIN = 64, ZOOM_MAX = 256;

    /** Valeurs enregistrées. */
    static final class Data {
        int taille = 96;
        /** Nombre de blocs visibles d'un bord à l'autre. */
        int zoom = 128;
        /** Opacité du cadre et de la carte, en %. */
        int opacite = 100;
        /** false = en haut à droite, true = en haut à gauche. */
        boolean gauche = false;
        boolean noms = true;
        boolean liste = true;
        boolean coordonnees = true;
        /** Décalage vertical supplémentaire, en pixels. */
        int decalage = 0;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data;

    static Data get() {
        if (data == null) load();
        return data;
    }

    static int taille() {
        return get().taille;
    }

    static void taille(int t) {
        get().taille = clamp(t, TAILLE_MIN, TAILLE_MAX);
        save();
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("citizenminimap-client.json");
    }

    private static void load() {
        data = new Data();
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                Data d = GSON.fromJson(r, Data.class);
                if (d != null) data = d;
            } catch (Exception e) {
                CitizenMinimap.LOGGER.warn("citizenminimap-client.json illisible, réglages par défaut");
            }
        }
        data.taille = clamp(data.taille, TAILLE_MIN, TAILLE_MAX);
        data.zoom = clamp(data.zoom, ZOOM_MIN, ZOOM_MAX);
        data.opacite = clamp(data.opacite, 20, 100);
        data.decalage = clamp(data.decalage, 0, 200);
    }

    static void save() {
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(get(), w);
            }
        } catch (Exception e) {
            CitizenMinimap.LOGGER.warn("Impossible d'enregistrer les réglages de la mini-carte", e);
        }
    }

    static void reset() {
        data = new Data();
        save();
    }
}
