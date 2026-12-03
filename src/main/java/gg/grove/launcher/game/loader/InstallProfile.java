package gg.grove.launcher.game.loader;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import gg.grove.launcher.game.version.Library;

import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InstallProfile(
        int spec,
        String profile,
        String version,
        String minecraft,
        String json,
        String path,
        Map<String, DataEntry> data,
        List<Processor> processors,
        List<Library> libraries,
        JsonNode versionInfo,
        Install install
) {
    public Map<String, DataEntry> dataOrEmpty() {
        return data == null ? Map.of() : data;
    }

    public List<Processor> processorsOrEmpty() {
        return processors == null ? List.of() : processors;
    }

    public List<Library> librariesOrEmpty() {
        return libraries == null ? List.of() : libraries;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataEntry(String client, String server) {
        public String forClient() {
            return client != null ? client : server;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Processor(
            List<String> sides,
            String jar,
            List<String> classpath,
            List<String> args,
            Map<String, String> outputs
    ) {
        public boolean appliesToClient() {
            return sides == null || sides.isEmpty() || sides.contains("client");
        }

        public List<String> classpathOrEmpty() {
            return classpath == null ? List.of() : classpath;
        }

        public List<String> argsOrEmpty() {
            return args == null ? List.of() : args;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Install(
            String profileName,
            String target,
            String path,
            String filePath,
            String minecraft,
            String version
    ) {
    }
}
