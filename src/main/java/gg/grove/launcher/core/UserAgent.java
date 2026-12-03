package gg.grove.launcher.core;

public final class UserAgent {

    public static final String VERSION = "0.2.0";

    private UserAgent() {
    }

    public static String value() {
        return "GroveLauncher/" + VERSION + " (+https://github.com/grovelauncherdev/grove-launcher)";
    }
}
