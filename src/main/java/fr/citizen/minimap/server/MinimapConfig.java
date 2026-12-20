package fr.citizen.minimap.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import fr.citizen.minimap.CitizenMinimap;
import net.neoforged.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** config/citizenminimap.json : zones où la carte s'affiche + entreprises ajoutées / masquées à la main. */
public final class MinimapConfig {

    public static final class Zone {
        public String nom;
        public String dimension;
        /** true = tout le monde (dimension) compte comme zone, sinon le rectangle ci-dessous. */
        public boolean mondeEntier;
        public int minX, minZ, maxX, maxZ;
        /** Si non vide : la zone suit cette région WorldGuard (ses limites sont mises à jour toutes seules). */
        public String region = "";

        public boolean contient(String dim, double x, double z) {
            if (!dimension.equals(dim)) return false;
            if (mondeEntier) return true;
            return x >= minX && x < maxX + 1 && z >= minZ && z < maxZ + 1;
        }

        public String decrire() {
            if (mondeEntier) return nom + " : tout le monde " + dimension;
            if (region != null && !region.isEmpty())
                return nom + " : région WorldGuard « " + region + " » (" + minX + " " + minZ + " à " + maxX + " " + maxZ + ")";
            return nom + " : " + dimension + " de " + minX + " " + minZ + " à " + maxX + " " + maxZ;
        }
    }

    public static final class Repere {
        public String nom;
        public String embleme = "";
        public String dimension;
        public int x, z;
    }

    public List<Zone> zones = new ArrayList<>();
    /** Entreprises posées à la main par un admin (en plus de la détection automatique). */
    public List<Repere> entreprises = new ArrayList<>();
    /** Noms d'entreprises détectées automatiquement mais que les admins ont retirées de la carte. */
    public List<String> masquees = new ArrayList<>();
    /** Liens forcés entreprise -> région WorldGuard, quand le nom de la région ne ressemble pas à celui de l'entreprise. */
    public java.util.Map<String, String> regionsEntreprises = new java.util.LinkedHashMap<>();
    /** Détection des entreprises par les régions WorldGuard (nom ou matricule de l'entreprise dans le nom de la région). */
    public boolean worldguard = true;
    /** Distance (en blocs) en dessous de laquelle deux coffres d'une même entreprise forment un seul repère. */
    public int regroupement = 48;

    // ------------------------------------------------------------------ fichier

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static MinimapConfig current = new MinimapConfig();

    public static MinimapConfig get() {
        return current;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("citizenminimap.json");
    }

    public static synchronized void load() {
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                MinimapConfig c = GSON.fromJson(r, MinimapConfig.class);
                if (c != null) {
                    if (c.zones == null) c.zones = new ArrayList<>();
                    if (c.entreprises == null) c.entreprises = new ArrayList<>();
                    if (c.masquees == null) c.masquees = new ArrayList<>();
                    if (c.regionsEntreprises == null) c.regionsEntreprises = new java.util.LinkedHashMap<>();
                    for (Zone z : c.zones) if (z.region == null) z.region = "";
                    if (c.regroupement <= 0) c.regroupement = 48;
                    current = c;
                }
            } catch (Exception e) {
                CitizenMinimap.LOGGER.error("citizenminimap.json illisible, la config actuelle est gardée", e);
            }
        } else {
            current = new MinimapConfig();
            save();
        }
    }

    public static synchronized void save() {
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("citizenminimap.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(current, w);
            }
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            CitizenMinimap.LOGGER.error("Impossible d'écrire citizenminimap.json", e);
        }
    }

    // ------------------------------------------------------------------ outils

    public Zone zone(String nom) {
        for (Zone z : zones) if (z.nom.equalsIgnoreCase(nom)) return z;
        return null;
    }

    public Zone zoneEn(String dim, double x, double z) {
        // Les rectangles passent avant les mondes entiers (une zone précise l'emporte).
        for (Zone zo : zones) if (!zo.mondeEntier && zo.contient(dim, x, z)) return zo;
        for (Zone zo : zones) if (zo.mondeEntier && zo.contient(dim, x, z)) return zo;
        return null;
    }

    public String regionForcee(String entreprise) {
        for (var e : regionsEntreprises.entrySet()) if (e.getKey().equalsIgnoreCase(entreprise)) return e.getValue();
        return null;
    }

    public boolean estMasquee(String nom) {
        String n = nom.toLowerCase(Locale.ROOT);
        for (String m : masquees) if (m.toLowerCase(Locale.ROOT).equals(n)) return true;
        return false;
    }
}
