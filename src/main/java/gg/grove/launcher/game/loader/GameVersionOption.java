package gg.grove.launcher.game.loader;

import java.time.Instant;

public record GameVersionOption(
        String id,
        String type,
        Instant releaseTime,
        boolean stable
) {
    public String label() {
        return id;
    }
}
