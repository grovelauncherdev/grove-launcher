package gg.grove.launcher.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Every mutable file lives under one root, which makes a portable install and
 * per-instance isolation straightforward.
 */
public final class AppPaths {

    private final Path root;

    public static AppPaths defaultPaths() {
        String override = System.getProperty("grove.home");
        if (override == null || override.isBlank()) {
            override = System.getenv("GROVE_HOME");
        }
        if (override != null && !override.isBlank()) {
            return new AppPaths(Path.of(override));
        }

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path root;
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            Path base = appData == null || appData.isBlank()
                    ? Path.of(System.getProperty("user.home"), "AppData", "Roaming")
                    : Path.of(appData);
            root = base.resolve("Grove");
        } else if (os.contains("mac")) {
            root = Path.of(System.getProperty("user.home"), "Library", "Application Support", "Grove");
        } else {
            String xdg = System.getenv("XDG_DATA_HOME");
            root = xdg == null || xdg.isBlank()
                    ? Path.of(System.getProperty("user.home"), ".local", "share", "grove")
                    : Path.of(xdg, "grove");
        }
        return new AppPaths(root);
    }

    public AppPaths(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public Path accountsVault() {
        return root.resolve("accounts.vault");
    }

    public Path accountsKeyFile() {
        return root.resolve(".vault.key");
    }

    public Path logs() {
        return root.resolve("logs");
    }

    public Path instances() {
        return root.resolve("instances");
    }

    public Path runtimes() {
        return root.resolve("runtime");
    }

    public Path cache() {
        return root.resolve("cache");
    }

    public Path web() {
        return root.resolve("web");
    }

    public void ensureDirectories() throws java.io.IOException {
        Files.createDirectories(root);
        Files.createDirectories(logs());
        Files.createDirectories(instances());
        Files.createDirectories(runtimes());
        Files.createDirectories(cache());
        Files.createDirectories(web());
    }
}
