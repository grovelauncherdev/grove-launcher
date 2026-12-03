package gg.grove.launcher.core;

import java.util.Locale;

public enum Platform {
    WINDOWS("windows"),
    MACOS("osx"),
    LINUX("linux");

    private final String mojangName;

    Platform(String mojangName) {
        this.mojangName = mojangName;
    }

    public String mojangName() {
        return mojangName;
    }

    public static Platform current() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return WINDOWS;
        }
        if (os.contains("mac")) {
            return MACOS;
        }
        return LINUX;
    }

    public static String arch() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (arch.equals("amd64") || arch.equals("x86_64")) {
            return "x86_64";
        }
        if (arch.equals("aarch64") || arch.equals("arm64")) {
            return "arm64";
        }
        if (arch.equals("x86") || arch.equals("i386") || arch.equals("i686")) {
            return "x86";
        }
        return arch;
    }

    public static String adoptiumArch() {
        return "arm64".equals(arch()) ? "aarch64" : "x64";
    }

    public static String adoptiumOs() {
        return switch (current()) {
            case WINDOWS -> "windows";
            case MACOS -> "mac";
            case LINUX -> "linux";
        };
    }
}
