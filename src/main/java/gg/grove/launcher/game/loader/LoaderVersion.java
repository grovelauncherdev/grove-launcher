package gg.grove.launcher.game.loader;

public record LoaderVersion(
        String version,
        boolean stable,
        boolean recommended,
        String build
) {
    public String label() {
        String suffix = recommended ? " · рекомендуется" : (!stable ? " · beta" : "");
        return version + suffix;
    }
}
