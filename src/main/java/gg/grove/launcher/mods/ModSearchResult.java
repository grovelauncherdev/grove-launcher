package gg.grove.launcher.mods;

import java.util.List;

public record ModSearchResult(
        String projectId,
        String slug,
        String title,
        String description,
        String iconUrl,
        String author,
        long downloads,
        List<String> categories,
        String projectType
) {
}
