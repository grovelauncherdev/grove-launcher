package gg.grove.launcher.game.settings;

import gg.grove.launcher.core.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Windows stores a per-application GPU preference in the current user's
 * registry. Grove writes it for the exact java.exe that starts the game, so
 * the choice survives launcher restarts and does not touch other applications.
 */
public final class GpuPreferences {

    private static final Logger log = LoggerFactory.getLogger(GpuPreferences.class);
    static final String KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";

    private GpuPreferences() {
    }

    public static boolean apply(Path executable, String mode) {
        if (executable == null || Platform.current() != Platform.WINDOWS) {
            return false;
        }
        List<GpuDetector.Gpu> gpus = GpuDetector.detect();
        String effective = resolve(mode, gpus);
        int preference = switch (effective) {
            case "discrete" -> 2;
            case "integrated" -> 1;
            default -> 0;
        };
        String valueName = canonical(executable);
        String value = merge(read(valueName), preference);
        boolean saved = write(valueName, value);
        if (saved) {
            log.info("GPU preference for {} is {} (GpuPreference={})", valueName, effective, preference);
        } else {
            log.warn("Could not save the GPU preference for {}", valueName);
        }
        return saved;
    }

    static String resolve(String mode, List<GpuDetector.Gpu> gpus) {
        String effective = normalize(mode);
        if ("auto".equals(effective)) {
            if (GpuDetector.hasDiscrete(gpus)) {
                return "discrete";
            }
            if (gpus.stream().anyMatch(gpu -> gpu.kind() == GpuDetector.Kind.INTEGRATED)) {
                return "integrated";
            }
            return "auto";
        }
        if ("discrete".equals(effective)
                && !gpus.isEmpty()
                && !GpuDetector.hasDiscrete(gpus)) {
            return "integrated";
        }
        return effective;
    }

    static String merge(String current, int preference) {
        List<String> parts = new ArrayList<>();
        if (current != null) {
            for (String part : current.split(";")) {
                String trimmed = part.trim();
                if (trimmed.isEmpty()
                        || trimmed.toLowerCase(Locale.ROOT).startsWith("gpupreference=")) {
                    continue;
                }
                parts.add(trimmed);
            }
        }
        parts.add(0, "GpuPreference=" + preference);
        return String.join(";", parts) + ";";
    }

    static String normalize(String mode) {
        if (mode == null) {
            return "auto";
        }
        return switch (mode.trim().toLowerCase(Locale.ROOT)) {
            case "discrete" -> "discrete";
            case "integrated" -> "integrated";
            default -> "auto";
        };
    }

    private static String canonical(Path executable) {
        try {
            return executable.toRealPath().toString();
        } catch (IOException e) {
            return executable.toAbsolutePath().normalize().toString();
        }
    }

    private static String read(String valueName) {
        try {
            ProcessBuilder builder = new ProcessBuilder("reg", "query", KEY, "/v", valueName);
            builder.redirectErrorStream(true);
            Process process = builder.start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset());
            for (String line : output.split("\\R")) {
                int marker = line.indexOf("REG_SZ");
                if (marker >= 0) {
                    return line.substring(marker + "REG_SZ".length()).trim();
                }
            }
        } catch (IOException e) {
            log.debug("Could not read the GPU preference for {}", valueName, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private static boolean write(String valueName, String value) {
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "reg", "add", KEY,
                    "/v", valueName,
                    "/t", "REG_SZ",
                    "/d", value,
                    "/f"
            );
            builder.redirectErrorStream(true);
            Process process = builder.start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException e) {
            log.debug("Could not write the GPU preference for {}", valueName, e);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
