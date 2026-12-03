package gg.grove.launcher.update;

import java.time.Instant;

public record UpdateInfo(
        boolean available,
        String currentVersion,
        String latestVersion,
        String title,
        String notes,
        String pageUrl,
        String downloadUrl,
        String assetName,
        Instant publishedAt,
        String message
) {
    public static UpdateInfo none(String currentVersion, String message) {
        return new UpdateInfo(false, currentVersion, currentVersion, null, null, null, null, null, null, message);
    }
}
