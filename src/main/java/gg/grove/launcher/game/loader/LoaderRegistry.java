package gg.grove.launcher.game.loader;

import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.LoaderType;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class LoaderRegistry {

    private final Map<LoaderType, LoaderService> services = new EnumMap<>(LoaderType.class);

    public LoaderRegistry(
            FabricService fabric,
            QuiltService quilt,
            ForgeService forge,
            NeoForgeService neoForge
    ) {
        services.put(LoaderType.FABRIC, fabric);
        services.put(LoaderType.QUILT, quilt);
        services.put(LoaderType.FORGE, forge);
        services.put(LoaderType.NEOFORGE, neoForge);
    }

    public LoaderService get(LoaderType type) {
        LoaderService service = services.get(type);
        if (service == null) {
            throw new IllegalArgumentException("No loader service for " + type);
        }
        return service;
    }

    public CompletableFuture<String> install(
            LoaderType type,
            String gameVersion,
            String loaderVersion,
            ProgressListener progress
    ) {
        if (type == LoaderType.VANILLA) {
            return CompletableFuture.completedFuture(gameVersion);
        }
        return get(type).install(gameVersion, loaderVersion, progress);
    }
}
