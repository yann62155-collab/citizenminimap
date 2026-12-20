package fr.citizen.minimap.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Bouton « Configurer » dans la liste des mods. Appelé seulement côté client. */
public final class MinimapClientSetup {
    private MinimapClientSetup() {}

    public static void init(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (IConfigScreenFactory) (mod, parent) -> new MinimapSettingsScreen(parent));
    }
}
