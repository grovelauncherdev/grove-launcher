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
        boolean enabled,
        String contentType,
        String location
) {
    public ContentType type() {
        return ContentType.fromId(contentType);
    }

    /**
     * Path relative to the instance's game folder. Old entries written before
     * content types existed only have a file name, so they fall back to mods.
     */
    public String relativePath() {
        if (location != null && !location.isBlank()) {
            return location;
        }
        return type().folder() + "/" + fileName;
    }

    public InstalledMod withEnabled(boolean value) {
        return new InstalledMod(projectId, versionId, name, fileName, versionNumber,
                iconUrl, downloads, installedAt, value, contentType, location);
    }
}
