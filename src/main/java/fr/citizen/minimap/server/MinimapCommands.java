package fr.citizen.minimap.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /cminimap (admins) :
 *   zone monde <nom>                      -> tout le monde où l'on se trouve affiche la carte
 *   zone rayon <blocs> <nom>              -> carré autour de soi
 *   zone coins <x1> <z1> <x2> <z2> <nom>  -> rectangle précis
 *   zone supprimer <nom> | zone liste
 *   entreprise ajouter <nom>              -> pose une entreprise à sa position
 *   entreprise embleme <CODE> <nom>       -> change l'emblème d'une entreprise posée à la main
 *   entreprise supprimer <nom>            -> retire (ou masque une entreprise détectée)
 *   entreprise afficher <nom>             -> ré-affiche une entreprise masquée
 *   entreprise liste | ici | recharger
 */
final class MinimapCommands {
    private MinimapCommands() {}

    private static final SuggestionProvider<CommandSourceStack> ZONES = (ctx, b) -> {
        List<String> n = new ArrayList<>();
        for (MinimapConfig.Zone z : MinimapConfig.get().zones) n.add(z.nom);
        return SharedSuggestionProvider.suggest(n, b);
    };

    private static final SuggestionProvider<CommandSourceStack> ENTREPRISES = (ctx, b) -> {
        List<String> n = new ArrayList<>();
        for (MinimapServer.Repere r : MinimapServer.tous()) n.add(r.nom());
        return SharedSuggestionProvider.suggest(n, b);
    };

    private static final SuggestionProvider<CommandSourceStack> SANS_POSITION = (ctx, b) -> {
        List<String> n = new ArrayList<>();
        for (EconomyLink.Entreprise e : MinimapServer.sansPosition()) n.add(e.nom());
        return SharedSuggestionProvider.suggest(n, b);
    };

    private static final SuggestionProvider<CommandSourceStack> MASQUEES =
            (ctx, b) -> SharedSuggestionProvider.suggest(MinimapConfig.get().masquees, b);

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("cminimap")
                .requires(s -> s.hasPermission(2))
                .executes(MinimapCommands::aide)
                .then(Commands.literal("zone")
                        .then(Commands.literal("monde")
                                .then(Commands.argument("nom", StringArgumentType.greedyString())
                                        .executes(MinimapCommands::zoneMonde)))
                        .then(Commands.literal("rayon")
                                .then(Commands.argument("blocs", IntegerArgumentType.integer(8, 5000))
                                        .then(Commands.argument("nom", StringArgumentType.greedyString())
                                                .executes(MinimapCommands::zoneRayon))))
                        .then(Commands.literal("coins")
                                .then(Commands.argument("x1", IntegerArgumentType.integer())
                                        .then(Commands.argument("z1", IntegerArgumentType.integer())
                                                .then(Commands.argument("x2", IntegerArgumentType.integer())
                                                        .then(Commands.argument("z2", IntegerArgumentType.integer())
                                                                .then(Commands.argument("nom", StringArgumentType.greedyString())
                                                                        .executes(MinimapCommands::zoneCoins)))))))
                        .then(Commands.literal("supprimer")
                                .then(Commands.argument("nom", StringArgumentType.greedyString()).suggests(ZONES)
                                        .executes(MinimapCommands::zoneSupprimer)))
                        .then(Commands.literal("liste").executes(MinimapCommands::zoneListe)))
                .then(Commands.literal("entreprise")
                        .then(Commands.literal("ajouter")
                                .then(Commands.argument("nom", StringArgumentType.greedyString()).suggests(SANS_POSITION)
                                        .executes(MinimapCommands::entAjouter)))
                        .then(Commands.literal("embleme")
                                .then(Commands.argument("code", StringArgumentType.word())
                                        .then(Commands.argument("nom", StringArgumentType.greedyString()).suggests(ENTREPRISES)
                                                .executes(MinimapCommands::entEmbleme))))
                        .then(Commands.literal("supprimer")
                                .then(Commands.argument("nom", StringArgumentType.greedyString()).suggests(ENTREPRISES)
                                        .executes(MinimapCommands::entSupprimer)))
                        .then(Commands.literal("afficher")
                                .then(Commands.argument("nom", StringArgumentType.greedyString()).suggests(MASQUEES)
                                        .executes(MinimapCommands::entAfficher)))
                        .then(Commands.literal("liste").executes(MinimapCommands::entListe)))
                .then(Commands.literal("ici").executes(MinimapCommands::ici))
                .then(Commands.literal("recharger").executes(MinimapCommands::recharger)));
    }

    // ------------------------------------------------------------------ zones

    private static int zoneMonde(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MinimapConfig.Zone z = nouvelleZone(c, p);
        z.mondeEntier = true;
        return sauverZone(c, z);
    }

    private static int zoneRayon(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int r = IntegerArgumentType.getInteger(c, "blocs");
        MinimapConfig.Zone z = nouvelleZone(c, p);
        int x = p.getBlockX(), zz = p.getBlockZ();
        z.minX = x - r; z.maxX = x + r; z.minZ = zz - r; z.maxZ = zz + r;
        return sauverZone(c, z);
    }

    private static int zoneCoins(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int x1 = IntegerArgumentType.getInteger(c, "x1"), z1 = IntegerArgumentType.getInteger(c, "z1");
        int x2 = IntegerArgumentType.getInteger(c, "x2"), z2 = IntegerArgumentType.getInteger(c, "z2");
        MinimapConfig.Zone z = nouvelleZone(c, p);
        z.minX = Math.min(x1, x2); z.maxX = Math.max(x1, x2);
        z.minZ = Math.min(z1, z2); z.maxZ = Math.max(z1, z2);
        return sauverZone(c, z);
    }

    private static MinimapConfig.Zone nouvelleZone(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        MinimapConfig.Zone z = new MinimapConfig.Zone();
        z.nom = StringArgumentType.getString(c, "nom").trim();
        z.dimension = p.level().dimension().location().toString();
        return z;
    }

    private static int sauverZone(CommandContext<CommandSourceStack> c, MinimapConfig.Zone z) {
        MinimapConfig cfg = MinimapConfig.get();
        boolean remplace = cfg.zones.removeIf(o -> o.nom.equalsIgnoreCase(z.nom));
        cfg.zones.add(z);
        MinimapConfig.save();
        MinimapServer.changed();
        ok(c, (remplace ? "Zone remplacée : " : "Zone créée : ") + z.decrire());
        return 1;
    }

    private static int zoneSupprimer(CommandContext<CommandSourceStack> c) {
        String nom = StringArgumentType.getString(c, "nom").trim();
        if (MinimapConfig.get().zones.removeIf(z -> z.nom.equalsIgnoreCase(nom))) {
            MinimapConfig.save();
            MinimapServer.changed();
            ok(c, "Zone supprimée : " + nom);
            return 1;
        }
        err(c, "Aucune zone nommée « " + nom + " ».");
        return 0;
    }

    private static int zoneListe(CommandContext<CommandSourceStack> c) {
        List<MinimapConfig.Zone> zones = MinimapConfig.get().zones;
        if (zones.isEmpty()) {
            err(c, "Aucune zone : la carte ne s'affiche nulle part. Exemple : /cminimap zone rayon 150 Spawn");
            return 0;
        }
        titre(c, "Zones avec mini-carte (" + zones.size() + ")");
        for (MinimapConfig.Zone z : zones) ligne(c, z.decrire());
        return zones.size();
    }

    // ------------------------------------------------------------------ entreprises

    private static int entAjouter(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String nom = StringArgumentType.getString(c, "nom").trim();
        MinimapConfig cfg = MinimapConfig.get();
        cfg.entreprises.removeIf(r -> r.nom.equalsIgnoreCase(nom));
        cfg.masquees.removeIf(m -> m.equalsIgnoreCase(nom));
        MinimapConfig.Repere r = new MinimapConfig.Repere();
        r.nom = nom;
        r.embleme = MinimapServer.emblemeDe(nom);
        r.dimension = p.level().dimension().location().toString();
        r.x = p.getBlockX();
        r.z = p.getBlockZ();
        cfg.entreprises.add(r);
        MinimapConfig.save();
        MinimapServer.changed();
        ok(c, "Entreprise « " + nom + " » placée en " + r.x + " " + r.z + ".");
        return 1;
    }

    private static int entEmbleme(CommandContext<CommandSourceStack> c) {
        String code = StringArgumentType.getString(c, "code").toUpperCase(Locale.ROOT);
        String nom = StringArgumentType.getString(c, "nom").trim();
        if (!code.matches("[A-Z]{3}")) {
            err(c, "L'emblème est un code de 3 lettres (FOR, MEN, TAV, POT, POI, BAN, ACA...).");
            return 0;
        }
        for (MinimapConfig.Repere r : MinimapConfig.get().entreprises) {
            if (r.nom.equalsIgnoreCase(nom)) {
                r.embleme = code;
                MinimapConfig.save();
                MinimapServer.changed();
                ok(c, "Emblème de « " + r.nom + " » : " + code);
                return 1;
            }
        }
        err(c, "« " + nom + " » n'a pas été posée à la main. Les entreprises détectées gardent l'emblème de Citizen Economy.");
        return 0;
    }

    private static int entSupprimer(CommandContext<CommandSourceStack> c) {
        String nom = StringArgumentType.getString(c, "nom").trim();
        MinimapConfig cfg = MinimapConfig.get();
        boolean manuelle = cfg.entreprises.removeIf(r -> r.nom.equalsIgnoreCase(nom));
        boolean detectee = false;
        for (MinimapServer.Repere r : MinimapServer.tous()) if (r.nom().equalsIgnoreCase(nom)) detectee = true;
        if (detectee && !cfg.estMasquee(nom)) cfg.masquees.add(nom);
        if (!manuelle && !detectee) {
            err(c, "Aucune entreprise « " + nom + " » sur la carte.");
            return 0;
        }
        MinimapConfig.save();
        MinimapServer.changed();
        ok(c, detectee
                ? "« " + nom + " » est masquée de la carte (/cminimap entreprise afficher pour la remettre)."
                : "« " + nom + " » est retirée de la carte.");
        return 1;
    }

    private static int entAfficher(CommandContext<CommandSourceStack> c) {
        String nom = StringArgumentType.getString(c, "nom").trim();
        if (MinimapConfig.get().masquees.removeIf(m -> m.equalsIgnoreCase(nom))) {
            MinimapConfig.save();
            MinimapServer.changed();
            ok(c, "« " + nom + " » est de nouveau sur la carte.");
            return 1;
        }
        err(c, "« " + nom + " » n'est pas masquée.");
        return 0;
    }

    private static int entListe(CommandContext<CommandSourceStack> c) {
        MinimapConfig cfg = MinimapConfig.get();
        List<MinimapServer.Repere> list = MinimapServer.tous();
        titre(c, "Entreprises sur la carte (" + list.size() + ")");
        for (MinimapServer.Repere r : list) {
            MinimapConfig.Zone z = cfg.zoneEn(r.dimension(), r.x() + 0.5, r.z() + 0.5);
            ligne(c, r.nom() + (r.embleme().isEmpty() ? "" : " [" + r.embleme() + "]") + " — " + r.x() + " " + r.z()
                    + (z == null ? " (hors des zones, invisible)" : " (" + z.nom + ")"));
        }
        List<EconomyLink.Entreprise> manquantes = MinimapServer.sansPosition();
        if (!manquantes.isEmpty()) {
            titre(c, "Sans position (" + manquantes.size() + ") — aucun coffre d'entreprise posé");
            ligne(c, "Va devant l'entreprise et clique sur son nom :");
            for (EconomyLink.Entreprise e : manquantes) {
                String cmd = "/cminimap entreprise ajouter " + e.nom();
                c.getSource().sendSuccess(() -> Component.literal("  ➤ " + e.nom()
                                + (e.embleme().isEmpty() ? "" : " [" + e.embleme() + "]"))
                        .withStyle(st -> st.withColor(ChatFormatting.AQUA).withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, cmd))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                        Component.literal("Placer « " + e.nom() + " » à ta position")))), false);
            }
        }
        if (!cfg.masquees.isEmpty()) ligne(c, "Masquées : " + String.join(", ", cfg.masquees));
        return list.size();
    }

    // ------------------------------------------------------------------ divers

    private static int ici(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String z = MinimapServer.zoneDe(p);
        if (z == null) err(c, "Tu n'es dans aucune zone : pas de mini-carte ici (" + p.level().dimension().location() + ").");
        else ok(c, "Tu es dans la zone « " + z + " » : la mini-carte est affichée.");
        return z == null ? 0 : 1;
    }

    private static int recharger(CommandContext<CommandSourceStack> c) {
        MinimapConfig.load();
        MinimapServer.refreshNow();
        MinimapServer.changed();
        ok(c, "Configuration rechargée, entreprises relues.");
        return 1;
    }

    private static int aide(CommandContext<CommandSourceStack> c) {
        titre(c, "Citizen Minimap");
        ligne(c, "/cminimap zone rayon <blocs> <nom> — carte dans un carré autour de toi");
        ligne(c, "/cminimap zone coins <x1> <z1> <x2> <z2> <nom> — carte dans un rectangle");
        ligne(c, "/cminimap zone monde <nom> — carte dans tout ce monde");
        ligne(c, "/cminimap zone supprimer <nom> | zone liste");
        ligne(c, "/cminimap entreprise ajouter <nom> — place une entreprise ici");
        ligne(c, "/cminimap entreprise embleme <CODE> <nom> | supprimer | afficher | liste");
        ligne(c, "/cminimap ici | recharger");
        ligne(c, "Les entreprises de Citizen Economy apparaissent seules là où sont leurs coffres d'entreprise.");
        return 1;
    }

    private static void titre(CommandContext<CommandSourceStack> c, String t) {
        c.getSource().sendSuccess(() -> Component.literal("— " + t + " —").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
    }

    private static void ligne(CommandContext<CommandSourceStack> c, String t) {
        c.getSource().sendSuccess(() -> Component.literal(t).withStyle(ChatFormatting.YELLOW), false);
    }

    private static void ok(CommandContext<CommandSourceStack> c, String t) {
        c.getSource().sendSuccess(() -> Component.literal(t).withStyle(ChatFormatting.GREEN), true);
    }

    private static void err(CommandContext<CommandSourceStack> c, String t) {
        c.getSource().sendFailure(Component.literal(t));
    }
}
