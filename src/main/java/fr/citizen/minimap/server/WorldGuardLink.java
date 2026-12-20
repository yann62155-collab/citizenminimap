package fr.citizen.minimap.server;

import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lecture (seule) des régions WorldGuard : port NeoForge (WorldGuard Ported) ou plugin sur serveur hybride.
 * On lit directement les fichiers regions.yml, au format WorldGuard, sans dépendre de l'API du mod.
 */
final class WorldGuardLink {
    private WorldGuardLink() {}

    /** Région ramenée à son rectangle (vue du dessus). */
    record Region(String id, String dimension, int minX, int minZ, int maxX, int maxZ, String fichier) {
        int centreX() { return Math.floorDiv(minX + maxX, 2); }
        int centreZ() { return Math.floorDiv(minZ + maxZ, 2); }
    }

    private static volatile List<Path> fichiers = List.of();
    private static volatile long dernierScan;
    private static volatile String etat = "pas encore lu";

    static String etat() {
        return etat;
    }

    static List<Path> fichiers() {
        return fichiers;
    }

    /** Lit toutes les régions connues. Appelé sur le fil de fond, toutes les 30 s. */
    static List<Region> lire(MinecraftServer server) {
        long now = System.currentTimeMillis();
        if (now - dernierScan > 5 * 60_000L || fichiers.isEmpty() && now - dernierScan > 60_000L) {
            fichiers = chercher(server);
            dernierScan = now;
        }
        List<Region> out = new ArrayList<>();
        for (Path f : fichiers) {
            try {
                String dim = dimension(server, f.getParent().getFileName().toString());
                out.addAll(parse(Files.readAllLines(f, StandardCharsets.UTF_8), dim, f.toString()));
            } catch (Exception e) {
                CitizenMinimap.LOGGER.debug("regions.yml illisible : {} ({})", f, e.toString());
            }
        }
        etat = fichiers.isEmpty() ? "aucun fichier regions.yml trouvé"
                : fichiers.size() + " fichier(s) regions.yml, " + out.size() + " région(s)";
        return out;
    }

    // ------------------------------------------------------------------ fichiers

    private static final Set<String> IGNORES = Set.of("region", "entities", "poi", "data", "playerdata", "advancements",
            "stats", "mods", "libraries", "logs", "crash-reports", "backups", "versions", ".git", "DIM1", "DIM-1",
            "citizeneconomy", "defaultconfigs", "kubejs", "resourcepacks", "shaderpacks", "screenshots");

    private static List<Path> chercher(MinecraftServer server) {
        Set<Path> found = new HashSet<>();
        Path racine = FMLPaths.GAMEDIR.get();
        try {
            Files.walkFileTree(racine, Set.of(), 7, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    return dir != racine && IGNORES.contains(dir.getFileName().toString())
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (file.getFileName().toString().equalsIgnoreCase("regions.yml")
                            && file.toString().toLowerCase(Locale.ROOT).contains("worldguard")) {
                        found.add(file.toAbsolutePath().normalize());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            CitizenMinimap.LOGGER.debug("Recherche WorldGuard : {}", e.toString());
        }
        return List.copyOf(found);
    }

    /** Dossier de monde WorldGuard (« world », « world_nether », « minecraft_overworld »...) -> dimension. */
    static String dimension(MinecraftServer server, String dossier) {
        String d = norm(dossier);
        for (ResourceKey<Level> k : server.levelKeys()) {
            String ns = k.location().getNamespace(), path = k.location().getPath();
            if (d.equals(norm(k.location().toString())) || d.equals(norm(ns + "_" + path))
                    || (!ns.equals("minecraft") && d.equals(norm(path)))) {
                return k.location().toString();
            }
        }
        String level = norm(server.getWorldData().getLevelName());
        if (d.contains("nether") || d.equals("dim1") && dossier.contains("-")) return "minecraft:the_nether";
        if (d.endsWith("theend") || d.endsWith("end") || dossier.equals("DIM1")) return "minecraft:the_end";
        if (d.equals(level) || d.equals("world") || d.contains("overworld")) return "minecraft:overworld";
        return "minecraft:overworld";
    }

    // ------------------------------------------------------------------ format regions.yml

    private static final Pattern NUM = Pattern.compile("\\b([xyz])\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)");

    /** Lecteur minimal du format WorldGuard : régions sous « regions: », cuboid (min/max) ou poly2d (points). */
    static List<Region> parse(List<String> lines, String dim, String fichier) {
        List<Region> out = new ArrayList<>();
        int regionsIndent = -1, idIndent = -1;
        String id = null;
        String section = "";
        int sectionIndent = -1;
        double[] b = null; // minX, minZ, maxX, maxZ
        boolean global = false;

        for (String raw : lines) {
            String line = raw.replace("\t", "    ");
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int ind = line.length() - line.stripLeading().length();

            if (regionsIndent < 0) {
                if (t.equals("regions:")) regionsIndent = ind;
                continue;
            }
            if (ind <= regionsIndent) break; // fin de la section regions

            if (idIndent < 0 || ind <= idIndent) {
                if (id != null && b != null && !global) out.add(region(id, dim, b, fichier));
                idIndent = ind;
                id = cle(t);
                b = null;
                global = false;
                section = "";
                sectionIndent = -1;
                continue;
            }
            // Contenu d'une région
            boolean elementDeListe = t.startsWith("-") && section.equals("points") && ind >= sectionIndent;
            if (!elementDeListe && (ind <= sectionIndent || sectionIndent < 0)) {
                String k = cle(t);
                section = k;
                sectionIndent = ind;
                if (k.equals("type") && t.toLowerCase(Locale.ROOT).contains("global")) global = true;
            }
            if (section.equals("min") || section.equals("max") || section.equals("points")) {
                Matcher m = NUM.matcher(t);
                Double x = null, z = null;
                while (m.find()) {
                    double v = Double.parseDouble(m.group(2));
                    if (m.group(1).equals("x")) x = v;
                    else if (m.group(1).equals("z")) z = v;
                }
                if (b == null && (x != null || z != null)) b = new double[]{Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                if (x != null) { b[0] = Math.min(b[0], x); b[2] = Math.max(b[2], x); }
                if (z != null) { b[1] = Math.min(b[1], z); b[3] = Math.max(b[3], z); }
            }
        }
        if (id != null && b != null && !global) out.add(region(id, dim, b, fichier));
        out.removeIf(r -> r.minX() > r.maxX() || r.minZ() > r.maxZ());
        return out;
    }

    private static Region region(String id, String dim, double[] b, String fichier) {
        return new Region(id, dim, (int) Math.floor(b[0]), (int) Math.floor(b[1]),
                (int) Math.floor(b[2]), (int) Math.floor(b[3]), fichier);
    }

    private static String cle(String t) {
        int i = t.indexOf(':');
        String k = (i < 0 ? t : t.substring(0, i)).trim();
        if (k.startsWith("- ")) k = k.substring(2).trim();
        if (k.length() >= 2 && (k.startsWith("'") || k.startsWith("\""))) k = k.substring(1, k.length() - 1);
        return k;
    }

    // ------------------------------------------------------------------ correspondance région <-> entreprise

    /** Minuscules, sans accents ni ponctuation : « Taverne du Dragon » -> « tavernedudragon ». */
    static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** La région porte-t-elle le nom ou le matricule de l'entreprise ? */
    static boolean correspond(String regionId, String nom, String matricule) {
        String r = norm(regionId), n = norm(nom), m = norm(matricule);
        if (r.isEmpty()) return false;
        if (r.equals(n) || (!m.isEmpty() && r.equals(m))) return true;
        // « taverne_du_dragon_rdc », « ent_taverne » : on accepte si le nom complet est dedans (assez long pour éviter les erreurs).
        if (n.length() >= 5 && r.contains(n)) return true;
        return !m.isEmpty() && m.length() >= 4 && r.contains(m);
    }
}
