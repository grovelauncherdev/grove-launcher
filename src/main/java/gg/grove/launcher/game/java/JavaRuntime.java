package gg.grove.launcher.game.java;

import java.nio.file.Path;

public record JavaRuntime(
        Path executable,
        Path home,
        String version,
        int major,
        String vendor,
        boolean managed
) {
    public String label() {
        return "Java " + major + " · " + vendor + " · " + version;
    }

    public String shortLabel() {
        return "Java " + major;
    }
}
