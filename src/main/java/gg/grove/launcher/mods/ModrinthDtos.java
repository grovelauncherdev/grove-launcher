package gg.grove.launcher.mods;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

public final class ModrinthDtos {

    private ModrinthDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SearchResponse(List<Hit> hits, int offset, int limit, int total_hits) {
        public List<Hit> hitsOrEmpty() {
            return hits == null ? List.of() : hits;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Hit(
            String project_id,
            String slug,
            String title,
            String description,
            String author,
            String icon_url,
            long downloads,
            List<String> categories,
            String project_type,
            String latest_version,
            List<String> versions
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Project(
            String id,
            String slug,
            String title,
            String description,
            String body,
            String icon_url,
            List<String> categories,
            String project_type,
            long downloads,
            long followers,
            List<String> game_versions,
            List<String> loaders,
            String source_url,
            String issues_url,
            String wiki_url,
            String discord_url,
            String license,
            String client_side,
            String server_side,
            String updated,
            String published
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Version(
            String id,
            String project_id,
            String name,
            String version_number,
            String version_type,
            List<String> game_versions,
            List<String> loaders,
            List<File> files,
            List<Dependency> dependencies,
            String date_published,
            long downloads
    ) {
        public List<File> filesOrEmpty() {
            return files == null ? List.of() : files;
        }

        public List<Dependency> dependenciesOrEmpty() {
            return dependencies == null ? List.of() : dependencies;
        }

        public File primaryFile() {
            return filesOrEmpty().stream()
                    .filter(File::primary)
                    .findFirst()
                    .orElseGet(() -> filesOrEmpty().isEmpty() ? null : filesOrEmpty().get(0));
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record File(
            String url,
            String filename,
            Hashes hashes,
            long size,
            boolean primary,
            String file_type
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Hashes(String sha1, String sha512) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dependency(
            String version_id,
            String project_id,
            String file_name,
            String dependency_type
    ) {
        public boolean required() {
            return "required".equalsIgnoreCase(dependency_type);
        }
    }
}
