package gg.grove.launcher.game.settings;

import gg.grove.launcher.core.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Finds the display adapters Windows knows about. Names are enough to tell a
 * discrete card from an integrated one; the registry query is fast and does
 * not need PowerShell or WMI.
 */
public final class GpuDetector {

    private static final Logger log = LoggerFactory.getLogger(GpuDetector.class);
    private static final String DISPLAY_CLASS =
            "HKLM\\SYSTEM\\CurrentControlSet\\Control\\Class\\{4d36e968-e325-11ce-bfc1-08002be10318}";

    private static volatile List<Gpu> cached;

    private GpuDetector() {
    }

    public enum Kind {
        DISCRETE("discrete", "Дискретная"),
        INTEGRATED("integrated", "Встроенная"),
        OTHER("other", "Другая");

        private final String id;
        private final String label;

        Kind(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }
    }

    public record Gpu(String name, Kind kind) {
    }

    public static List<Gpu> detect() {
        List<Gpu> local = cached;
        if (local != null) {
            return local;
        }
        synchronized (GpuDetector.class) {
            if (cached == null) {
                cached = detectUncached();
            }
            return cached;
        }
    }

    public static void invalidate() {
        cached = null;
    }

    public static boolean hasDiscrete(List<Gpu> gpus) {
        return gpus != null && gpus.stream().anyMatch(gpu -> gpu.kind() == Kind.DISCRETE);
    }

    private static List<Gpu> detectUncached() {
        if (Platform.current() != Platform.WINDOWS) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>(queryRegistry());
        if (names.isEmpty()) {
            names.addAll(queryPowerShell());
        }
        List<Gpu> result = new ArrayList<>();
        for (String name : names) {
            Kind kind = classify(name);
            if (kind != null) {
                result.add(new Gpu(name, kind));
            }
        }
        result.sort(Comparator.comparingInt(gpu -> switch (gpu.kind()) {
            case DISCRETE -> 0;
            case INTEGRATED -> 1;
            case OTHER -> 2;
        }));
        return List.copyOf(result);
    }

    private static List<String> queryRegistry() {
        List<String> names = new ArrayList<>();
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "reg", "query", DISPLAY_CLASS, "/s", "/v", "DriverDesc"
            );
            builder.redirectErrorStream(true);
            Process process = builder.start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.debug("Display adapter registry query timed out");
                return names;
            }
            String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset());
            for (String line : output.split("\\R")) {
                int marker = line.indexOf("REG_SZ");
                if (marker < 0) {
                    continue;
                }
                String name = line.substring(marker + "REG_SZ".length()).trim();
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        } catch (IOException e) {
            log.debug("Could not read display adapters from the registry", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return names;
    }

    /**
     * Fallback for systems where the registry layout is unusual. This is slower,
     * so it only runs when the registry produced nothing.
     */
    private static List<String> queryPowerShell() {
        List<String> names = new ArrayList<>();
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "powershell", "-NoProfile", "-NonInteractive", "-Command",
                    "Get-CimInstance Win32_VideoController | Select-Object -ExpandProperty Name"
            );
            builder.redirectErrorStream(true);
            Process process = builder.start();
            if (!process.waitFor(8, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return names;
            }
            String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset());
            for (String line : output.split("\\R")) {
                String name = line.trim();
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        } catch (IOException e) {
            log.debug("Could not read display adapters through PowerShell", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return names;
    }

    static Kind classify(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String value = name.toLowerCase(Locale.ROOT);
        if (isVirtual(value)) {
            return null;
        }
        if (value.contains("nvidia")
                || value.contains("geforce")
                || value.contains("quadro")
                || value.contains("tesla")) {
            return Kind.DISCRETE;
        }
        if (value.contains("amd")
                || value.contains("radeon")
                || value.contains("firepro")
                || value.contains("instinct")) {
            if (value.contains("rx ")
                    || value.contains("radeon pro")
                    || value.contains("firepro")
                    || value.contains("instinct")
                    || value.contains("radeon vii")) {
                return Kind.DISCRETE;
            }
            if (value.contains("graphics")
                    || value.contains("vega")
                    || value.matches(".*\\b[5-9]\\d{2}m\\b.*")) {
                return Kind.INTEGRATED;
            }
            return Kind.DISCRETE;
        }
        if (value.contains("intel")) {
            if (value.contains("arc")) {
                return Kind.DISCRETE;
            }
            return Kind.INTEGRATED;
        }
        if (value.contains("apple m") || value.contains("adreno") || value.contains("qualcomm")) {
            return Kind.INTEGRATED;
        }
        return Kind.OTHER;
    }

    private static boolean isVirtual(String value) {
        return value.contains("microsoft basic")
                || value.contains("microsoft remote")
                || value.contains("remote display")
                || value.contains("virtual")
                || value.contains("vmware")
                || value.contains("virtualbox")
                || value.contains("citrix")
                || value.contains("parsec")
                || value.contains("sunshine")
                || value.contains("spacedesk")
                || value.contains("displaylink");
    }
}
