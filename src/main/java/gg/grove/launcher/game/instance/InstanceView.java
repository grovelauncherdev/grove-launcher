package gg.grove.launcher.game.instance;

import java.time.Instant;
import java.util.List;

public record InstanceView(
        String id,
        String name,
        String minecraftVersion,
        String loader,
        String loaderLabel,
        String loaderVersion,
        String versionId,
        int memoryMb,
        String javaPath,
        int requiredJavaMajor,
        List<String> jvmArgs,
        int width,
        int height,
        boolean fullscreen,
        boolean demo,
        Instant createdAt,
        Instant lastPlayed,
        boolean running,
        int modCount,
        String directory
) {
    public static InstanceView of(
            Instance instance,
            java.nio.file.Path instancesRoot,
            boolean running,
            int modCount,
            int requiredJavaMajor
    ) {
        return new InstanceView(
                instance.id(),
                instance.name(),
                instance.minecraftVersion(),
                instance.loader().id(),
                instance.loader().label(),
                instance.loaderVersion(),
                instance.versionId(),
                instance.memoryMb(),
                instance.javaPathOrNull(),
                requiredJavaMajor,
                instance.jvmArgs(),
                instance.width(),
                instance.height(),
                instance.fullscreen(),
                instance.demo(),
                instance.createdAt(),
                instance.lastPlayed(),
                running,
                modCount,
                instance.directory(instancesRoot).toString()
        );
    }
}
