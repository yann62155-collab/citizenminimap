package fr.citizen.minimap.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Écran « Mini-carte » : curseurs de taille, zoom, opacité, position, et options d'affichage. Aperçu en direct. */
public final class MinimapSettingsScreen extends Screen {
    private final Screen parent;

    public MinimapSettingsScreen(Screen parent) {
        super(Component.literal("Mini-carte du royaume"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        MinimapSettings.Data d = MinimapSettings.get();
        int w = 150, h = 20, gap = 4;
        int left = width / 2 - w - gap / 2, right = width / 2 + gap / 2;
        int y = Math.max(32, height / 6);

        addRenderableWidget(new Slider(left, y, w, h, "Taille", MinimapSettings.TAILLE_MIN, MinimapSettings.TAILLE_MAX, 4,
                d.taille, v -> d.taille = v, v -> v + " px"));
        addRenderableWidget(new Slider(right, y, w, h, "Zoom", MinimapSettings.ZOOM_MIN, MinimapSettings.ZOOM_MAX, 16,
                d.zoom, v -> d.zoom = v, v -> v + " blocs"));
        y += h + gap;
        addRenderableWidget(new Slider(left, y, w, h, "Opacité", 20, 100, 5,
                d.opacite, v -> d.opacite = v, v -> v + " %"));
        addRenderableWidget(new Slider(right, y, w, h, "Hauteur", 0, 200, 2,
                d.decalage, v -> d.decalage = v, v -> v == 0 ? "en haut" : "+" + v + " px"));
        y += h + gap;
        addRenderableWidget(CycleButton.<Boolean>builder(b -> Component.literal(b ? "à gauche" : "à droite"))
                .withValues(false, true).withInitialValue(d.gauche)
                .create(left, y, w, h, Component.literal("Position"), (btn, v) -> d.gauche = v));
        addRenderableWidget(CycleButton.onOffBuilder(d.coordonnees)
                .create(right, y, w, h, Component.literal("Coordonnées"), (btn, v) -> d.coordonnees = v));
        y += h + gap;
        addRenderableWidget(CycleButton.onOffBuilder(d.noms)
                .create(left, y, w, h, Component.literal("Noms sur la carte"), (btn, v) -> d.noms = v));
        addRenderableWidget(CycleButton.onOffBuilder(d.liste)
                .create(right, y, w, h, Component.literal("Liste des entreprises"), (btn, v) -> d.liste = v));
        y += h + gap * 3;
        addRenderableWidget(Button.builder(Component.literal("Par défaut"), b -> {
            MinimapSettings.reset();
            rebuildWidgets();
        }).bounds(left, y, w, h).build());
        addRenderableWidget(Button.builder(Component.literal("Terminé"), b -> onClose()).bounds(right, y, w, h).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 12, 0xFFC9A24A);
        g.drawCenteredString(font, Component.literal("Aperçu en direct sur le côté — la carte n'apparaît en jeu qu'au spawn et à l'Académie"),
                width / 2, height - 14, 0xFFA89A80);
        MinimapRenderer.renderPreview(g, partialTick);
    }

    @Override
    public void removed() {
        MinimapSettings.save();
    }

    @Override
    public void onClose() {
        MinimapSettings.save();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    /** Curseur entier avec un pas. */
    private static final class Slider extends AbstractSliderButton {
        private final String label;
        private final int min, max, step;
        private final IntConsumer setter;
        private final IntFunction<String> fmt;

        Slider(int x, int y, int w, int h, String label, int min, int max, int step, int value,
               IntConsumer setter, IntFunction<String> fmt) {
            super(x, y, w, h, Component.empty(), (value - min) / (double) (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.setter = setter;
            this.fmt = fmt;
            updateMessage();
        }

        private int current() {
            int v = (int) Math.round(min + value * (max - min));
            v = Math.round(v / (float) step) * step;
            return Math.max(min, Math.min(max, v));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + " : " + fmt.apply(current())));
        }

        @Override
        protected void applyValue() {
            setter.accept(current());
        }
    }
}
