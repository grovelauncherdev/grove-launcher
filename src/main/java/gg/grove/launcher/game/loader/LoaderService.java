package gg.grove.launcher.game.loader;

import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.LoaderType;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface LoaderService {

    LoaderType type();

    CompletableFuture<List<GameVersionOption>> gameVersions(boolean includeSnapshots);

    CompletableFuture<List<LoaderVersion>> versions(String gameVersion);

    CompletableFuture<String> install(String gameVersion, String loaderVersion, ProgressListener progress);
}
