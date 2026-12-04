package gg.grove.launcher.game.settings;

import java.util.List;
import java.util.Locale;

public record LauncherSettings(
        int memoryMb,
        int width,
        int height,
        boolean fullscreen,
        List<String> jvmArgs,
        String theme,
        boolean closeOnLaunch,
        String activeInstanceId,
        boolean autoUpdate,
        boolean showSnapshots,
        String javaPath,
        String gpu,
        String accent
) {
    public LauncherSettings {
        memoryMb = Math.min(32768, Math.max(1024, memoryMb));
        width = Math.min(7680, Math.max(640, width));
        height = Math.min(4320, Math.max(480, height));
        jvmArgs = jvmArgs == null ? List.of() : List.copyOf(jvmArgs);
        theme = theme == null || theme.isBlank() ? "system" : theme;
        activeInstanceId = activeInstanceId == null || activeInstanceId.isBlank() ? null : activeInstanceId;
        javaPath = javaPath == null || javaPath.isBlank() ? null : javaPath;
        gpu = normalizeGpu(gpu);
        accent = normalizeAccent(accent);
    }

    public static LauncherSettings defaults() {
        return new LauncherSettings(
                4096,
                1280,
                720,
                false,
                List.of(),
                "system",
                false,
                null,
                true,
                false,
                null,
                "auto",
                null
        );
    }

    public LauncherSettings withMemory(int value) {
        return new LauncherSettings(value, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withResolution(int newWidth, int newHeight, boolean newFullscreen) {
        return new LauncherSettings(memoryMb, newWidth, newHeight, newFullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withJvmArgs(List<String> value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, value, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withTheme(String value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, value,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withAccent(String value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, value);
    }

    public LauncherSettings withCloseOnLaunch(boolean value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                value, activeInstanceId, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withActiveInstance(String value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, value, autoUpdate, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withAutoUpdate(boolean value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, value, showSnapshots, javaPath, gpu, accent);
    }

    public LauncherSettings withShowSnapshots(boolean value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, value, javaPath, gpu, accent);
    }

    public LauncherSettings withJavaPath(String value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, value, gpu, accent);
    }

    public LauncherSettings withGpu(String value) {
        return new LauncherSettings(memoryMb, width, height, fullscreen, jvmArgs, theme,
                closeOnLaunch, activeInstanceId, autoUpdate, showSnapshots, javaPath, value, accent);
    }

    private static String normalizeGpu(String value) {
        if (value == null) {
            return "auto";
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "discrete" -> "discrete";
            case "integrated" -> "integrated";
            default -> "auto";
        };
    }

    private static String normalizeAccent(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String hex = value.trim();
        if (!hex.startsWith("#")) {
            hex = "#" + hex;
        }
        if (hex.matches("(?i)#[0-9a-f]{3}")) {
            char[] digits = hex.substring(1).toCharArray();
            hex = "#" + digits[0] + digits[0] + digits[1] + digits[1] + digits[2] + digits[2];
        }
        return hex.matches("(?i)#[0-9a-f]{6}") ? hex.toLowerCase(Locale.ROOT) : null;
    }
}
