package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Library(
        String name,
        LibraryDownloads downloads,
        Map<String, String> natives,
        List<Rule> rules,
        Extract extract,
        String url
) {
    public MavenPath coordinate() {
        return MavenPath.parse(name);
    }

    public Artifact artifact() {
        return downloads == null ? null : downloads.artifact();
    }

    public Map<String, Artifact> classifiers() {
        return downloads == null || downloads.classifiers() == null
                ? Map.of()
                : downloads.classifiers();
    }

    public String nativeClassifier(gg.grove.launcher.core.Platform platform) {
        if (natives != null) {
            String classifier = natives.get(platform.mojangName());
            if (classifier != null && !classifier.isBlank()) {
                return classifier;
            }
        }
        String classifier = coordinate().classifier();
        if (classifier != null && classifier.startsWith("natives-")) {
            return classifier;
        }
        return null;
    }

    public boolean isNative(gg.grove.launcher.core.Platform platform) {
        return nativeClassifier(platform) != null;
    }

    public Artifact nativeArtifact(gg.grove.launcher.core.Platform platform) {
        String classifier = nativeClassifier(platform);
        if (classifier == null) {
            return null;
        }
        Artifact fromMap = classifiers().get(classifier);
        if (fromMap != null) {
            return fromMap;
        }
        Artifact artifact = artifact();
        if (artifact != null && coordinate().classifier() != null
                && coordinate().classifier().equals(classifier)) {
            return artifact;
        }
        return null;
    }

    public List<String> exclude() {
        return extract == null ? List.of() : extract.excludeOrEmpty();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LibraryDownloads(Artifact artifact, Map<String, Artifact> classifiers) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Extract(List<String> exclude) {
        public List<String> excludeOrEmpty() {
            return exclude == null ? List.of() : exclude;
        }
    }
}
