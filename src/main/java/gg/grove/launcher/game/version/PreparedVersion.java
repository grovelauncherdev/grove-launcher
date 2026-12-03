package gg.grove.launcher.game.version;

import java.nio.file.Path;
import java.util.List;

public record PreparedVersion(
        VersionMeta meta,
        Path clientJar,
        Path librariesDir,
        Path assetsDir,
        String assetIndexId,
        Path loggingConfig,
        List<Path> classpath,
        List<NativeJar> nativeJars,
        Path gameAssets
) {
    public record NativeJar(Path jar, List<String> excludes) {
    }
}
