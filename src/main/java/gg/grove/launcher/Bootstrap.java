package gg.grove.launcher;

import gg.grove.launcher.core.AppPaths;

/**
 * Sets the log location before any class asks SLF4J for a logger, then hands
 * over to the real entry point.
 */
public final class Bootstrap {

    private Bootstrap() {
    }

    public static void main(String[] args) {
        AppPaths paths = AppPaths.defaultPaths();
        System.setProperty("grove.home", paths.root().toString());
        System.setProperty("grove.logs", paths.logs().toString());
        GroveApp.main(args);
    }
}
