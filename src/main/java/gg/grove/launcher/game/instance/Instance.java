package gg.grove.launcher.game.instance;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record Instance(
        String id,
        String name,
        String minecraftVersion,
        LoaderType loader,
        String loaderVersion,
        String versionId,
        int memoryMb,
        String javaPath,
        List<String> jvmArgs,
        int width,
        int height,
        boolean fullscreen,
        boolean demo,
        Instant createdAt,
        Instant lastPlayed
) {
    public Instance {
        Objects.requireNonNull(id, "id");
        name = name == null || name.isBlank() ? "Новый инстанс" : name.trim();
        minecraftVersion = minecraftVersion == null ? "" : minecraftVersion;
        loader = loader == null ? LoaderType.VANILLA : loader;
        loaderVersion = loaderVersion == null ? "" : loaderVersion;
        versionId = versionId == null || versionId.isBlank() ? minecraftVersion : versionId;
        memoryMb = Math.max(1024, memoryMb);
        jvmArgs = jvmArgs == null ? List.of() : List.copyOf(jvmArgs);
        width = width <= 0 ? 1280 : width;
        height = height <= 0 ? 720 : height;
        createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public Path directory(Path instancesRoot) {
        return instancesRoot.resolve(id);
    }

    public Path gameDir(Path instancesRoot) {
        return directory(instancesRoot).resolve("game");
    }

    public Path nativesDir(Path instancesRoot) {
        return directory(instancesRoot).resolve("natives");
    }

    public Path modsDir(Path instancesRoot) {
        return gameDir(instancesRoot).resolve("mods");
    }

    public Path logsDir(Path instancesRoot) {
        return gameDir(instancesRoot).resolve("logs");
    }

    public Path crashReportsDir(Path instancesRoot) {
        return gameDir(instancesRoot).resolve("crash-reports");
    }

    public String javaPathOrNull() {
        return javaPath == null || javaPath.isBlank() ? null : javaPath;
    }

    public Instance withName(String value) {
        return new Instance(id, value, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, javaPath, jvmArgs, width, height, fullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withRuntime(LoaderType newLoader, String newLoaderVersion, String newVersionId) {
        return new Instance(id, name, minecraftVersion, newLoader, newLoaderVersion, newVersionId,
                memoryMb, javaPath, jvmArgs, width, height, fullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withMemory(int value) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                value, javaPath, jvmArgs, width, height, fullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withJavaPath(String value) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, value, jvmArgs, width, height, fullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withJvmArgs(List<String> value) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, javaPath, value, width, height, fullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withResolution(int newWidth, int newHeight, boolean newFullscreen) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, javaPath, jvmArgs, newWidth, newHeight, newFullscreen, demo, createdAt, lastPlayed);
    }

    public Instance withDemo(boolean value) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, javaPath, jvmArgs, width, height, fullscreen, value, createdAt, lastPlayed);
    }

    public Instance withLastPlayed(Instant value) {
        return new Instance(id, name, minecraftVersion, loader, loaderVersion, versionId,
                memoryMb, javaPath, jvmArgs, width, height, fullscreen, demo, createdAt, value);
    }
}
