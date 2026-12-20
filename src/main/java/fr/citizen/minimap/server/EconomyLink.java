package fr.citizen.minimap.server;

import fr.citizen.minimap.CitizenMinimap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Lecture (seule) de la base de Citizen Economy pour trouver où sont les entreprises.
 * Une entreprise (active ou suspendue) est placée là où son patron a posé ses coffres d'entreprise.
 * Si Citizen Economy n'est pas installé, on renvoie simplement une liste vide.
 */
final class EconomyLink {
    private EconomyLink() {}

    /** Un coffre d'entreprise active. */
    record Coffre(String entreprise, String embleme, String dimension, int x, int z) {}

    /** Une entreprise ouverte (active ou suspendue), avec ou sans coffre. */
    record Entreprise(String nom, String embleme, String matricule) {}

    /** Résultat d'une lecture : coffres placés + liste de toutes les entreprises ouvertes. */
    record Lecture(List<Coffre> coffres, List<Entreprise> entreprises) {}

    private static Driver driver;

    static Lecture lire(MinecraftServer server) {
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("citizeneconomy");
        Path db = dir.resolve("citizeneconomy.db");
        List<Coffre> out = new ArrayList<>();
        List<Entreprise> ents = new ArrayList<>();
        Lecture lecture = new Lecture(out, ents);
        if (!Files.exists(db)) return lecture;
        try {
            Driver d = driver(dir.resolve("lib").resolve("sqlite-jdbc.jar"));
            if (d == null) return lecture;
            try (Connection c = d.connect("jdbc:sqlite:" + db.toAbsolutePath(), new Properties())) {
                if (c == null) return lecture;
                try (Statement s = c.createStatement()) {
                    s.execute("PRAGMA busy_timeout=3000");
                    s.execute("PRAGMA query_only=ON");
                    try (ResultSet rs = s.executeQuery(
                            "SELECT c.name, COALESCE(c.emblem,''), ch.dimension, ch.x, ch.z "
                                    + "FROM company_chests ch JOIN companies c ON c.id = ch.company_id "
                                    + "WHERE c.status IN ('ACTIVE','SUSPENDED')")) {
                        while (rs.next()) {
                            out.add(new Coffre(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5)));
                        }
                    }
                    try (ResultSet rs = s.executeQuery(
                            "SELECT name, COALESCE(emblem,''), COALESCE(matricule,'') FROM companies WHERE status IN ('ACTIVE','SUSPENDED') ORDER BY name")) {
                        while (rs.next()) ents.add(new Entreprise(rs.getString(1), rs.getString(2), rs.getString(3)));
                    }
                }
            }
        } catch (Throwable t) {
            // Table absente (ancienne version de Citizen Economy), base verrouillée... on réessaiera plus tard.
            CitizenMinimap.LOGGER.debug("Lecture des entreprises impossible pour l'instant : {}", t.toString());
        }
        return lecture;
    }

    private static synchronized Driver driver(Path jar) {
        if (driver != null) return driver;
        // 1) Réutiliser le driver déjà chargé par Citizen Economy (une seule copie de la bibliothèque native).
        try {
            Class<?> cls = Class.forName("fr.citizen.economy.persistence.SqliteDriver");
            Field f = cls.getDeclaredField("cached");
            f.setAccessible(true);
            Object o = f.get(null);
            if (o instanceof Driver d) return driver = d;
        } catch (Throwable ignored) {
        }
        // 2) Sinon, charger le driver extrait par Citizen Economy dans un chargeur isolé.
        try {
            if (!Files.exists(jar)) return null;
            ClassLoader loader = new ChildFirst(jar.toUri().toURL(), EconomyLink.class.getClassLoader());
            Class<?> cls = Class.forName("org.sqlite.JDBC", true, loader);
            return driver = (Driver) cls.getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            CitizenMinimap.LOGGER.warn("Driver SQLite introuvable, détection automatique des entreprises désactivée : {}", t.toString());
            return null;
        }
    }

    private static final class ChildFirst extends URLClassLoader {
        ChildFirst(URL url, ClassLoader parent) {
            super(new URL[]{url}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("org.sqlite.")) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) c = findClass(name);
                if (resolve) resolveClass(c);
                return c;
            }
        }
    }
}
