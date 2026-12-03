package gg.grove.launcher.game.launch;

import java.nio.file.Path;

public record GameStart(
        String instanceId,
        long pid,
        String logFile
) {
}
