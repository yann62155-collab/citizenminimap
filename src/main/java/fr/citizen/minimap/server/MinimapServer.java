package fr.citizen.minimap.server;

import fr.citizen.minimap.CitizenMinimap;
import fr.citizen.minimap.network.MinimapStatePayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Décide qui voit la carte, et avec quelles entreprises. */
public final class MinimapServer {
    private MinimapServer() {}

    /** Un repère prêt à envoyer, avec sa dimension. */
    record Repere(String nom, String embleme, String dimension, int x, int z) {}

    private static volatile List<Repere> auto = List.of();
    /** Entreprises ouvertes de Citizen Economy (pour repérer celles qui n'ont pas encore de position). */
    private static volatile List<EconomyLink.Entreprise> connues = List.of();
    /** Régions WorldGuard lues au dernier passage. */
    private static volatile List<WorldGuardLink.Region> regions = List.of();
    /** D'où vient chaque repère automatique (« coffres » / « région xxx »), pour /cminimap entreprise liste. */
    private static volatile java.util.Map<String, String> sources = java.util.Map.of();
    private static volatile int version = 0;
    private static ScheduledExecutorService worker;
    private static MinecraftServer server;

    /** Dernier état envoyé à chaque joueur ("" = carte retirée). */
    private static final Map<UUID, String> SENT = new HashMap<>();

    // ------------------------------------------------------------------ cycle de vie

    static void start(MinecraftServer s) {
        server = s;
        MinimapConfig.load();
        SENT.clear();
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "CitizenMinimap-entreprises");
            t.setDaemon(true);
            return t;
        });
        // Les entreprises sont relues toutes les 30 s : un nouveau coffre d'entreprise apparaît vite sur la carte.
        worker.scheduleWithFixedDelay(MinimapServer::refreshAuto, 2, 30, TimeUnit.SECONDS);
    }

    static void stop() {
        if (worker != null) worker.shutdownNow();
        worker = null;
        server = null;
        SENT.clear();
        auto = List.of();
    }

    static void refreshNow() {
        if (worker != null) worker.execute(MinimapServer::refreshAuto);
    }

    /** À appeler après toute modification de la config par commande. */
    static void changed() {
        version++;
    }

    private static void refreshAuto() {
        MinecraftServer s = server;
        if (s == null) return;
        try {
            MinimapConfig cfg = MinimapConfig.get();
            EconomyLink.Lecture lecture = EconomyLink.lire(s);
            connues = List.copyOf(lecture.entreprises());
            List<WorldGuardLink.Region> rg = WorldGuardLink.lire(s);
            regions = List.copyOf(rg);
            java.util.Map<String, String> src = new java.util.HashMap<>();

            List<Repere> fresh = new ArrayList<>();

            // 1) Bâtiments Citizen Patron (/patron) : reliés par matricule, position la plus sûre.
            for (PatronLink.Batiment b : PatronLink.lire(s)) {
                EconomyLink.Entreprise ent = null;
                for (EconomyLink.Entreprise e : lecture.entreprises()) {
                    if (!b.matricule().isEmpty() && e.matricule().equalsIgnoreCase(b.matricule())) { ent = e; break; }
                }
                if (ent == null && !lecture.entreprises().isEmpty()) continue; // entreprise fermée ou supprimée
                String nom = ent != null ? ent.nom() : (b.entreprise().isEmpty() ? b.nom() : b.entreprise());
                String key = nom.toLowerCase(java.util.Locale.ROOT);
                if (src.containsKey(key)) continue; // plusieurs bâtiments : on garde le premier
                fresh.add(new Repere(nom, ent != null ? ent.embleme() : "", b.dimension(), b.centreX(), b.centreZ()));
                src.put(key, "bâtiment /patron « " + b.nom() + " »");
            }

            // 2) Coffres d'entreprise, pour celles qui n'ont pas de bâtiment /patron.
            for (Repere r : regrouper(lecture.coffres(), cfg.regroupement)) {
                String key = r.nom().toLowerCase(java.util.Locale.ROOT);
                if (src.containsKey(key) && !src.get(key).equals("coffres d'entreprise")) continue;
                fresh.add(r);
                src.put(key, "coffres d'entreprise");
            }

            // 3) Entreprises sans bâtiment ni coffre : on cherche une région WorldGuard à leur nom (ou forcée par un admin).
            for (EconomyLink.Entreprise e : lecture.entreprises()) {
                String key = e.nom().toLowerCase(java.util.Locale.ROOT);
                String forcee = cfg.regionForcee(e.nom());
                if (src.containsKey(key) && forcee == null) continue;
                if (forcee == null && !cfg.worldguard) continue;
                WorldGuardLink.Region best = null;
                for (WorldGuardLink.Region r : rg) {
                    boolean ok = forcee != null ? r.id().equalsIgnoreCase(forcee)
                            : WorldGuardLink.correspond(r.id(), e.nom(), e.matricule());
                    if (!ok) continue;
                    long area = (long) (r.maxX() - r.minX() + 1) * (r.maxZ() - r.minZ() + 1);
                    long bestArea = best == null ? Long.MAX_VALUE : (long) (best.maxX() - best.minX() + 1) * (best.maxZ() - best.minZ() + 1);
                    if (area < bestArea) best = r; // la plus petite = le bâtiment, pas le quartier
                }
                if (best == null) continue;
                if (forcee != null) fresh.removeIf(r -> r.nom().equalsIgnoreCase(e.nom()));
                fresh.add(new Repere(e.nom(), e.embleme(), best.dimension(), best.centreX(), best.centreZ()));
                src.put(key, "région WorldGuard « " + best.id() + " »");
            }
            sources = src;

            // Zones liées à une région : on suit ses limites.
            boolean zonesChangees = false;
            for (MinimapConfig.Zone z : cfg.zones) {
                if (z.region == null || z.region.isEmpty()) continue;
                for (WorldGuardLink.Region r : rg) {
                    if (!r.id().equalsIgnoreCase(z.region) || !r.dimension().equals(z.dimension)) continue;
                    if (z.minX != r.minX() || z.minZ != r.minZ() || z.maxX != r.maxX() || z.maxZ != r.maxZ()) {
                        z.minX = r.minX(); z.minZ = r.minZ(); z.maxX = r.maxX(); z.maxZ = r.maxZ();
                        zonesChangees = true;
                    }
                }
            }
            if (zonesChangees) {
                MinimapConfig.save();
                version++;
            }
            if (!fresh.equals(auto)) {
                auto = fresh;
                version++;
            }
        } catch (Throwable t) {
            CitizenMinimap.LOGGER.warn("Rafraîchissement des entreprises impossible", t);
        }
    }

    /** Plusieurs coffres proches d'une même entreprise = un seul repère, placé au milieu. */
    static List<Repere> regrouper(List<EconomyLink.Coffre> coffres, int distance) {
        List<Repere> out = new ArrayList<>();
        List<int[]> sommes = new ArrayList<>(); // x, z, nombre
        List<EconomyLink.Coffre> tetes = new ArrayList<>();
        long d2 = (long) distance * distance;
        for (EconomyLink.Coffre c : coffres) {
            int found = -1;
            for (int i = 0; i < tetes.size(); i++) {
                EconomyLink.Coffre h = tetes.get(i);
                int[] s = sommes.get(i);
                if (!h.entreprise().equals(c.entreprise()) || !h.dimension().equals(c.dimension())) continue;
                long cx = s[0] / s[2], cz = s[1] / s[2];
                long dx = c.x() - cx, dz = c.z() - cz;
                if (dx * dx + dz * dz <= d2) { found = i; break; }
            }
            if (found < 0) {
                tetes.add(c);
                sommes.add(new int[]{c.x(), c.z(), 1});
            } else {
                int[] s = sommes.get(found);
                s[0] += c.x(); s[1] += c.z(); s[2]++;
            }
        }
        for (int i = 0; i < tetes.size(); i++) {
            EconomyLink.Coffre h = tetes.get(i);
            int[] s = sommes.get(i);
            out.add(new Repere(h.entreprise(), h.embleme() == null ? "" : h.embleme(), h.dimension(), s[0] / s[2], s[1] / s[2]));
        }
        return out;
    }

    /** Toutes les entreprises connues : détectées (sauf masquées) + posées à la main. */
    static List<Repere> tous() {
        MinimapConfig cfg = MinimapConfig.get();
        List<Repere> list = new ArrayList<>();
        for (Repere r : auto) if (!cfg.estMasquee(r.nom())) list.add(r);
        for (MinimapConfig.Repere m : cfg.entreprises) {
            list.add(new Repere(m.nom, m.embleme == null ? "" : m.embleme, m.dimension, m.x, m.z));
        }
        return list;
    }

    /** Entreprises de Citizen Economy sans aucun coffre ni repère posé à la main : invisibles sur la carte. */
    static List<EconomyLink.Entreprise> sansPosition() {
        List<Repere> placees = tous();
        MinimapConfig cfg = MinimapConfig.get();
        List<EconomyLink.Entreprise> out = new ArrayList<>();
        for (EconomyLink.Entreprise e : connues) {
            if (cfg.estMasquee(e.nom())) continue;
            boolean ok = false;
            for (Repere r : placees) if (r.nom().equalsIgnoreCase(e.nom())) { ok = true; break; }
            if (!ok) out.add(e);
        }
        return out;
    }

    static List<WorldGuardLink.Region> regions() {
        return regions;
    }

    static String source(String nom) {
        String s = sources.get(nom.toLowerCase(java.util.Locale.ROOT));
        return s == null ? "posée à la main" : s;
    }

    /** Emblème connu dans Citizen Economy pour ce nom, ou "". */
    static String emblemeDe(String nom) {
        for (EconomyLink.Entreprise e : connues) if (e.nom().equalsIgnoreCase(nom)) return e.embleme();
        return "";
    }

    // ------------------------------------------------------------------ tick

    static void tick(MinecraftServer s) {
        MinimapConfig cfg = MinimapConfig.get();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.connection == null || !p.connection.hasChannel(MinimapStatePayload.TYPE)) continue;
            String dim = p.level().dimension().location().toString();
            MinimapConfig.Zone zone = p.isSpectator() ? null : cfg.zoneEn(dim, p.getX(), p.getZ());
            String key = zone == null ? "" : zone.nom + "#" + version;
            String last = SENT.get(p.getUUID());
            if (key.equals(last)) continue;
            SENT.put(p.getUUID(), key);
            PacketDistributor.sendToPlayer(p, zone == null ? MinimapStatePayload.hidden() : payload(zone));
        }
    }

    private static MinimapStatePayload payload(MinimapConfig.Zone zone) {
        List<MinimapStatePayload.Marker> markers = new ArrayList<>();
        for (Repere r : tous()) {
            if (zone.contient(r.dimension(), r.x() + 0.5, r.z() + 0.5)) {
                markers.add(new MinimapStatePayload.Marker(r.nom(), r.embleme(), r.x(), r.z()));
            }
        }
        return new MinimapStatePayload(zone.nom, markers);
    }

    static void forget(UUID id) {
        SENT.remove(id);
    }

    static String zoneDe(ServerPlayer p) {
        MinimapConfig.Zone z = MinimapConfig.get().zoneEn(p.level().dimension().location().toString(), p.getX(), p.getZ());
        return z == null ? null : z.nom;
    }
}
