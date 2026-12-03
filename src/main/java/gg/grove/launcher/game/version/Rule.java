package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import gg.grove.launcher.core.Platform;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Rule(
        String action,
        OsRule os,
        Map<String, Boolean> features
) {
    public boolean matches(Platform platform, Map<String, Boolean> activeFeatures) {
        if (os != null) {
            if (os.name() != null && !os.name().equals(platform.mojangName())) {
                return false;
            }
            if (os.arch() != null && !os.arch().equals(Platform.arch())) {
                return false;
            }
            if (os.version() != null) {
                String version = System.getProperty("os.version", "");
                try {
                    if (!Pattern.compile(os.version()).matcher(version).find()) {
                        return false;
                    }
                } catch (RuntimeException ignored) {
                    // A malformed optional pattern should not block the launcher.
                }
            }
        }
        if (features != null) {
            for (Map.Entry<String, Boolean> entry : features.entrySet()) {
                boolean actual = activeFeatures.getOrDefault(entry.getKey(), false);
                if (actual != Boolean.TRUE.equals(entry.getValue())) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean allows(List<Rule> rules, Platform platform, Map<String, Boolean> features) {
        if (rules == null || rules.isEmpty()) {
            return true;
        }
        boolean allowed = false;
        for (Rule rule : rules) {
            if (rule.matches(platform, features)) {
                allowed = "allow".equals(rule.action());
            }
        }
        return allowed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OsRule(String name, String arch, String version) {
    }
}
