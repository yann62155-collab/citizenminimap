package fr.citizen.minimap.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import fr.citizen.minimap.CitizenMinimap;
import fr.citizen.minimap.network.MinimapStatePayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Dessin de la mini-carte en haut à droite.
 *
 * Le terrain est lu dans les chunks déjà chargés par le client (aucune donnée envoyée par le serveur) :
 * chaque colonne de blocs donne une couleur, comme sur une carte Minecraft. Les couleurs sont gardées
 * dans un cache circulaire, et seules les colonnes nouvelles ou anciennes sont relues à chaque tick.
 */
final class MinimapRenderer {
    private MinimapRenderer() {}

    /** Nombre de blocs visibles de bord à bord (zoom réglé par le joueur). */
    private static int TEX = 128;
    /** Taille de la carte à l'écran (pixels d'interface), réglée par le joueur avec /minimap taille. */
    private static int size = 96;
    private static final int MARGIN = 6;
    private static final int CACHE = 512;
    private static final int MASK = CACHE - 1;

    private static final int GOLD = 0xFFC9A24A;
    private static final int GOLD_DARK = 0xFF7A5C22;
    private static final int INK = 0xFF1B130A;
    private static final int PARCHMENT = 0xFFE9D9B0;
    private static final int UNKNOWN = 0xFF3A2E1E;

    private static final ResourceLocation TEX_ID =
            ResourceLocation.fromNamespaceAndPath(CitizenMinimap.MODID, "dynamic/minimap");

    // Cache : couleur (ABGR pour NativeImage) + coordonnées de la colonne qu'elle représente.
    private static final int[] COLOR = new int[CACHE * CACHE];
    private static final long[] TAG = new long[CACHE * CACHE];
    private static final long NONE = Long.MIN_VALUE;

    private static DynamicTexture texture;
    private static boolean dirty;
    private static int refreshCursor;
    private static int centerX, centerZ;
    private static ClientLevel lastLevel;

    /** 0 = rangée hors écran, 1 = complètement visible. */
    private static float slide;
    private static long lastFrame;

    static {
        java.util.Arrays.fill(TAG, NONE);
    }

    static void reset() {
        java.util.Arrays.fill(TAG, NONE);
        lastLevel = null;
        slide = 0f;
    }

    // ------------------------------------------------------------------ tick : lecture du terrain

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return;
        boolean preview = mc.screen instanceof MinimapSettingsScreen;
        if (!MinimapClient.active() && slide <= 0f && !preview) return;
        TEX = MinimapSettings.get().zoom;

        if (level != lastLevel) {
            java.util.Arrays.fill(TAG, NONE);
            lastLevel = level;
        }

        centerX = player.getBlockX();
        centerZ = player.getBlockZ();
        int half = TEX / 2;
        int x0 = centerX - half, z0 = centerZ - half;

        // 1) colonnes jamais lues (en partant du centre vers l'extérieur pour que l'essentiel apparaisse d'abord)
        int budget = 3000;
        for (int ring = 0; ring <= half && budget > 0; ring++) {
            for (int dz = -ring; dz <= ring && budget > 0; dz++) {
                for (int dx = -ring; dx <= ring && budget > 0; dx++) {
                    if (Math.abs(dx) != ring && Math.abs(dz) != ring) continue;
                    int wx = centerX + dx, wz = centerZ + dz;
                    int i = index(wx, wz);
                    if (TAG[i] == tag(wx, wz)) continue;
                    budget -= sample(level, player, wx, wz, i) ? 1 : 0;
                }
            }
        }

        // 2) relecture continue des colonnes déjà connues (blocs posés / cassés)
        for (int n = 0; n < 640; n++) {
            refreshCursor = (refreshCursor + 1) % (TEX * TEX);
            int wx = x0 + refreshCursor % TEX, wz = z0 + refreshCursor / TEX;
            sample(level, player, wx, wz, index(wx, wz));
        }
        dirty = true;
    }

    private static int index(int wx, int wz) {
        return (wz & MASK) * CACHE + (wx & MASK);
    }

    private static long tag(int wx, int wz) {
        return ((long) wx << 32) | (wz & 0xFFFFFFFFL);
    }

    /** @return true si la colonne était chargée et a été lue. */
    private static boolean sample(ClientLevel level, LocalPlayer player, int wx, int wz, int i) {
        if (!level.getChunkSource().hasChunk(wx >> 4, wz >> 4)) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int y = surface(level, player, wx, wz, pos);
        int color;
        if (y == Integer.MIN_VALUE) {
            color = UNKNOWN_ABGR;
        } else {
            pos.set(wx, y, wz);
            BlockState state = level.getBlockState(pos);
            MapColor mc = state.getMapColor(level, pos);
            if (!state.getFluidState().isEmpty() && state.getFluidState().is(FluidTags.WATER)) {
                int depth = 0;
                while (depth < 12 && level.getFluidState(pos.move(0, -1, 0)).is(FluidTags.WATER)) depth++;
                MapColor.Brightness b = depth < 2 ? MapColor.Brightness.HIGH
                        : depth < 5 ? MapColor.Brightness.NORMAL : MapColor.Brightness.LOW;
                color = MapColor.WATER.calculateRGBColor(b);
            } else if (mc == MapColor.NONE) {
                color = UNKNOWN_ABGR;
            } else {
                // Relief : comme sur une carte Minecraft, plus clair si plus haut que le voisin du nord.
                int north = surface(level, player, wx, wz - 1, pos);
                MapColor.Brightness b = MapColor.Brightness.NORMAL;
                if (north != Integer.MIN_VALUE) {
                    if (y > north) b = MapColor.Brightness.HIGH;
                    else if (y < north) b = MapColor.Brightness.LOW;
                }
                color = mc.calculateRGBColor(b);
            }
        }
        COLOR[i] = color;
        TAG[i] = tag(wx, wz);
        return true;
    }

    private static final int UNKNOWN_ABGR = toAbgr(UNKNOWN);

    /** Hauteur du bloc visible d'en haut ; sous un plafond (Nether), on part de la tête du joueur. */
    private static int surface(ClientLevel level, LocalPlayer player, int wx, int wz, BlockPos.MutableBlockPos pos) {
        int min = level.getMinBuildHeight();
        if (level.dimensionType().hasCeiling()) {
            int start = Math.min(level.getMaxBuildHeight() - 1, player.getBlockY() + 2);
            boolean airAbove = false;
            for (int y = start; y > Math.max(min, start - 64); y--) {
                pos.set(wx, y, wz);
                BlockState s = level.getBlockState(pos);
                if (s.isAir()) { airAbove = true; continue; }
                if (airAbove && s.getMapColor(level, pos) != MapColor.NONE) return y;
                airAbove = false;
            }
            return Integer.MIN_VALUE;
        }
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
        // On saute les blocs invisibles sur une carte (verre, barrières...).
        for (int k = 0; k < 16 && y > min; k++, y--) {
            pos.set(wx, y, wz);
            BlockState s = level.getBlockState(pos);
            if (!s.isAir() && s.getMapColor(level, pos) != MapColor.NONE) return y;
            if (!s.getFluidState().isEmpty()) return y;
        }
        return y > min ? y : Integer.MIN_VALUE;
    }

    private static int toAbgr(int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    // ------------------------------------------------------------------ rendu

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen instanceof MinimapSettingsScreen) return; // l'écran de réglages dessine son propre aperçu

        // Animation : la carte glisse depuis le bord en entrant, et repart en sortant.
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        float target = MinimapClient.active() ? 1f : 0f;
        slide = target > slide ? Math.min(target, slide + dt * 3.5f) : Math.max(target, slide - dt * 3.5f);
        if (slide <= 0f) return;
        if (mc.options.hideGui || mc.gui.getDebugOverlay().showDebugScreen()) return;
        draw(g, delta.getGameTimeDeltaPartialTick(true), slide, MinimapClient.zone, MinimapClient.markers);
    }

    /** Aperçu dans l'écran de réglages : toujours affiché, même hors du spawn. */
    static void renderPreview(GuiGraphics g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        String zone = MinimapClient.active() ? MinimapClient.zone : "Aperçu";
        draw(g, partialTick, 1f, zone, MinimapClient.markers);
    }

    private static int alpha(int argb, float a) {
        int al = Math.round(((argb >>> 24) & 0xFF) * a);
        return (al << 24) | (argb & 0xFFFFFF);
    }

    private static void draw(GuiGraphics g, float partialTick, float anim, String zone,
                             List<MinimapStatePayload.Marker> markers) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        MinimapSettings.Data cfg = MinimapSettings.get();
        size = cfg.taille;
        TEX = cfg.zoom;
        float op = cfg.opacite / 100f;
        uploadIfNeeded();

        float ease = 1f - (1f - anim) * (1f - anim) * (1f - anim);
        int boxW = size + 8;
        int hidden = Math.round((1f - ease) * (boxW + MARGIN + 4));
        int x = cfg.gauche ? MARGIN - hidden : g.guiWidth() - MARGIN - boxW + hidden;
        int y = MARGIN + cfg.decalage + (cfg.gauche ? 0 : effectsOffset(player));

        int ink = alpha(INK, op), gold = alpha(GOLD, op), goldDark = alpha(GOLD_DARK, op);
        int mx = x + 4, my = y + 4;
        g.fill(x, y, x + boxW, y + boxW, ink);
        g.fill(x + 1, y + 1, x + boxW - 1, y + boxW - 1, gold);
        g.fill(x + 2, y + 2, x + boxW - 2, y + boxW - 2, goldDark);
        g.fill(x + 3, y + 3, x + boxW - 3, y + boxW - 3, ink);
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, op);
        g.blit(TEX_ID, mx, my, size, size, 0f, 0f, TEX, TEX, TEX, TEX);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        corners(g, x, y, boxW, op);

        Font font = mc.font;
        smallText(g, font, "N", mx + size / 2 - 1, y - 1, gold);

        float scale = size / (float) TEX;
        double px = player.getX(), pz = player.getZ();
        int cx = mx + size / 2, cy = my + size / 2;

        // Entreprises
        List<MinimapStatePayload.Marker> offMap = new ArrayList<>();
        g.enableScissor(mx, my, mx + size, my + size);
        for (MinimapStatePayload.Marker m : markers) {
            float rx = (float) ((m.x() + 0.5 - px) * scale);
            float rz = (float) ((m.z() + 0.5 - pz) * scale);
            if (Math.abs(rx) > size / 2f - 3 || Math.abs(rz) > size / 2f - 3) { offMap.add(m); continue; }
            marker(g, cx + Math.round(rx), cy + Math.round(rz), emblemColor(m.emblem()));
        }
        if (cfg.noms) {
            for (MinimapStatePayload.Marker m : markers) {
                if (offMap.contains(m)) continue;
                int sx = cx + Math.round((float) ((m.x() + 0.5 - px) * scale));
                int sy = cy + Math.round((float) ((m.z() + 0.5 - pz) * scale));
                String name = m.name().length() > 18 ? m.name().substring(0, 17) + "…" : m.name();
                int w = font.width(name) / 2;
                int lx = Mth.clamp(sx - w / 2, mx + 1, mx + size - w - 1);
                smallText(g, font, name, lx, sy + 4, 0xFFFFF4D6);
            }
        }
        g.disableScissor();

        // Entreprises hors du cadre : une petite pointe sur le bord, dans leur direction
        for (MinimapStatePayload.Marker m : offMap) {
            double dx = m.x() + 0.5 - px, dz = m.z() + 0.5 - pz;
            double k = (size / 2.0 - 2) / Math.max(Math.abs(dx), Math.abs(dz));
            int sx = cx + (int) Math.round(dx * k), sy = cy + (int) Math.round(dz * k);
            g.fill(sx - 1, sy - 1, sx + 2, sy + 2, INK);
            g.fill(sx, sy, sx + 1, sy + 1, emblemColor(m.emblem()));
        }

        // Le joueur : une flèche qui tourne avec son regard (nord en haut)
        float yaw = player.getViewYRot(partialTick);
        g.pose().pushPose();
        g.pose().translate(cx + 0.5f, cy + 0.5f, 0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(yaw + 180f));
        arrow(g);
        g.pose().popPose();

        // Bandeau : nom de la zone (+ coordonnées)
        int by = y + boxW + 1;
        int bh = cfg.coordonnees ? 21 : 13;
        g.fill(x, by, x + boxW, by + bh, ink);
        g.fill(x + 1, by + 1, x + boxW - 1, by + bh - 1, alpha(0xE0241A10, op));
        g.fill(x + 1, by + 1, x + boxW - 1, by + 2, goldDark);
        String title = font.plainSubstrByWidth(zone, boxW - 6);
        g.drawString(font, title, x + (boxW - font.width(title)) / 2, by + 3, GOLD, true);
        if (cfg.coordonnees) {
            smallTextCentered(g, font, "X " + player.getBlockX() + "  Z " + player.getBlockZ(), x + boxW / 2, by + 13, PARCHMENT);
        }

        // Les entreprises les plus proches, avec la distance
        if (!cfg.liste) return;
        List<MinimapStatePayload.Marker> sorted = new ArrayList<>(markers);
        sorted.sort((a, b) -> Double.compare(dist2(a, px, pz), dist2(b, px, pz)));
        int ly = by + bh + 1;
        int shown = Math.min(4, sorted.size());
        if (shown == 0) return;
        g.fill(x, ly, x + boxW, ly + 3 + shown * 9, ink);
        g.fill(x + 1, ly, x + boxW - 1, ly + 2 + shown * 9, alpha(0xD0241A10, op));
        for (int i = 0; i < shown; i++) {
            MinimapStatePayload.Marker m = sorted.get(i);
            int rowY = ly + 2 + i * 9;
            String dist = (int) Math.sqrt(dist2(m, px, pz)) + " m";
            g.fill(x + 4, rowY + 2, x + 8, rowY + 6, emblemColor(m.emblem()));
            int maxName = boxW - 18 - font.width(dist) / 2;
            smallText(g, font, trimHalf(font, m.name(), maxName), x + 11, rowY + 2, PARCHMENT);
            smallText(g, font, dist, x + boxW - 4 - font.width(dist) / 2, rowY + 2, GOLD);
        }
    }

    private static String trimHalf(Font font, String s, int maxHalfWidth) {
        // Le texte est dessiné à demi-taille : la largeur disponible compte double.
        String t = font.plainSubstrByWidth(s, maxHalfWidth * 2);
        return t.length() < s.length() && t.length() > 1 ? t.substring(0, t.length() - 1) + "…" : t;
    }

    private static double dist2(MinimapStatePayload.Marker m, double px, double pz) {
        double dx = m.x() + 0.5 - px, dz = m.z() + 0.5 - pz;
        return dx * dx + dz * dz;
    }

    /** Laisse la place aux icônes d'effets de potion, affichées elles aussi en haut à droite. */
    private static int effectsOffset(LocalPlayer player) {
        boolean good = false, bad = false;
        for (MobEffectInstance e : player.getActiveEffects()) {
            if (!e.showIcon()) continue;
            if (e.getEffect().value().isBeneficial()) good = true;
            else bad = true;
        }
        return bad ? 52 : good ? 26 : 0;
    }

    private static void uploadIfNeeded() {
        if (texture != null && texture.getPixels() != null && texture.getPixels().getWidth() != TEX) {
            texture.close();
            texture = null;
        }
        if (texture == null) {
            texture = new DynamicTexture(TEX, TEX, true);
            Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);
            dirty = true;
        }
        if (!dirty) return;
        dirty = false;
        NativeImage img = texture.getPixels();
        if (img == null) return;
        int half = TEX / 2;
        int x0 = centerX - half, z0 = centerZ - half;
        for (int v = 0; v < TEX; v++) {
            for (int u = 0; u < TEX; u++) {
                int wx = x0 + u, wz = z0 + v;
                int i = index(wx, wz);
                img.setPixelRGBA(u, v, TAG[i] == tag(wx, wz) ? COLOR[i] : UNKNOWN_ABGR);
            }
        }
        texture.upload();
    }

    // ------------------------------------------------------------------ petits dessins

    private static void corners(GuiGraphics g, int x, int y, int w, float op) {
        int[][] pts = {{x, y}, {x + w - 4, y}, {x, y + w - 4}, {x + w - 4, y + w - 4}};
        for (int[] p : pts) {
            g.fill(p[0], p[1], p[0] + 4, p[1] + 4, alpha(GOLD, op));
            g.fill(p[0] + 1, p[1] + 1, p[0] + 3, p[1] + 3, alpha(0xFF8E1B1B, op));
        }
    }

    private static void marker(GuiGraphics g, int x, int y, int color) {
        g.fill(x - 3, y - 2, x + 4, y + 3, INK);
        g.fill(x - 2, y - 3, x + 3, y + 4, INK);
        g.fill(x - 2, y - 2, x + 3, y + 3, GOLD);
        g.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    private static void arrow(GuiGraphics g) {
        // Pointe vers le haut (avant rotation), contour sombre puis intérieur clair.
        g.fill(-1, -5, 2, -4, INK);
        g.fill(-2, -4, 3, -2, INK);
        g.fill(-3, -2, 4, 1, INK);
        g.fill(-4, 1, 5, 4, INK);
        g.fill(0, -4, 1, -3, 0xFFFFFFFF);
        g.fill(-1, -3, 2, -1, 0xFFFFFFFF);
        g.fill(-2, -1, 3, 1, 0xFFFFFFFF);
        g.fill(-3, 1, -1, 3, 0xFFFFFFFF);
        g.fill(2, 1, 4, 3, 0xFFFFFFFF);
        g.fill(-1, 1, 2, 2, 0xFFC9A24A);
    }

    private static void smallText(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        g.pose().scale(0.5f, 0.5f, 1f);
        g.drawString(font, s, 0, 0, color, true);
        g.pose().popPose();
    }

    private static void smallTextCentered(GuiGraphics g, Font font, String s, int cx, int y, int color) {
        smallText(g, font, s, cx - font.width(s) / 4, y, color);
    }

    /** Couleur du repère selon l'emblème Citizen Economy de l'entreprise. */
    static int emblemColor(String emblem) {
        return switch (emblem == null ? "" : emblem) {
            case "FOR" -> 0xFFE07B39; // forgeron
            case "MEN" -> 0xFF9C6B3C; // menuisier
            case "RES", "TAV" -> 0xFFC0392B; // restaurant / taverne
            case "POT" -> 0xFF9B59B6; // potionniste
            case "POI" -> 0xFF3498DB; // poissonnier
            case "BAN" -> 0xFFF1C40F; // banque
            case "ACA" -> 0xFF3B5BDB; // académie
            default -> 0xFFEDE0C0;
        };
    }
}
