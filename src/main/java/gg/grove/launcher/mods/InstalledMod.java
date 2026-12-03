package gg.grove.launcher.mods;

import java.time.Instant;

public record InstalledMod(
        String projectId,
        String versionId,
        String name,
        String fileName,
        String versionNumber,
        String iconUrl,
        long downloads,
        Instant installedAt,
        boolean enabled
) {
    public InstalledMod withEnabled(boolean value) {
        return new InstalledMod(projectId, versionId, name, fileName, versionNumber,
                iconUrl, downloads, installedAt, value);
    }
}
