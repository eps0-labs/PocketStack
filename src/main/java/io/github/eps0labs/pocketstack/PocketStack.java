package io.github.eps0labs.pocketstack;

import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import io.github.eps0labs.pocketstack.config.PocketStackConfigLoader;
import io.github.eps0labs.pocketstack.domain.QuickStackPlanner;
import io.github.eps0labs.pocketstack.network.PocketStackNetworking;
import io.github.eps0labs.pocketstack.server.NearbyContainerScanner;
import io.github.eps0labs.pocketstack.server.PlayerCooldownGuard;
import io.github.eps0labs.pocketstack.server.QuickStackServerService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public class PocketStack implements ModInitializer {
    public static final String MOD_ID = "pocketstack";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static volatile PocketStackConfig config = PocketStackConfig.defaults();

    @Override
    public void onInitialize() {
        reloadConfig();

        QuickStackServerService serverService = new QuickStackServerService(
            new QuickStackPlanner(),
            new NearbyContainerScanner(),
            new PlayerCooldownGuard(),
            PocketStack::getConfig
        );
        PocketStackNetworking.registerPayloads();
        PocketStackNetworking.registerServerReceivers(serverService);

        LOGGER.info(
            "PocketStack initialized (searchRadius={}, includeHotbar={}, matchComponentsStrict={})",
            config.searchRadius(),
            config.includeHotbar(),
            config.matchComponentsStrict()
        );
    }

    public static PocketStackConfig getConfig() {
        return config;
    }

    public static PocketStackConfig reloadConfig() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(PocketStackConfigLoader.FILE_NAME);
        config = new PocketStackConfigLoader(configPath, LOGGER).load();
        return config;
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
