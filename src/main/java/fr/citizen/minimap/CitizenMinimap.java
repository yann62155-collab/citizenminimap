package fr.citizen.minimap;

import fr.citizen.minimap.network.MinimapNetwork;
import fr.citizen.minimap.server.MinimapServerEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Citizen Minimap : une mini-carte en haut à droite de l'écran, affichée uniquement dans
 * les zones choisies par les admins (le spawn et l'Académie). Les entreprises y sont placées
 * automatiquement. Dès que le joueur quitte ces zones, la carte se retire.
 */
@Mod(CitizenMinimap.MODID)
public class CitizenMinimap {
    public static final String MODID = "citizenminimap";
    public static final Logger LOGGER = LoggerFactory.getLogger("CitizenMinimap");

    public CitizenMinimap(IEventBus modBus, ModContainer container) {
        modBus.addListener(MinimapNetwork::register);
        NeoForge.EVENT_BUS.register(MinimapServerEvents.class);
        if (FMLEnvironment.dist == Dist.CLIENT) fr.citizen.minimap.client.MinimapClientSetup.init(container);
    }
}
