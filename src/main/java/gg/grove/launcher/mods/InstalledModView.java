package gg.grove.launcher.mods;

public record InstalledModView(
        String projectId,
        String versionId,
        String name,
        String fileName,
        String versionNumber,
        String iconUrl,
        long downloads,
        boolean enabled,
        boolean fileExists,
        String contentType,
        String location
) {
    public static InstalledModView of(InstalledMod mod, boolean fileExists) {
        return new InstalledModView(
                mod.projectId(),
                mod.versionId(),
                mod.name(),
                mod.fileName(),
                mod.versionNumber(),
                mod.iconUrl(),
                mod.downloads(),
                mod.enabled(),
                fileExists,
                mod.type().id(),
                mod.relativePath()
        );
    }
}
