package gg.grove.launcher.game.version;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loader profiles only describe their delta. The launcher has to put the
 * parent Minecraft version underneath before it can build a classpath.
 */
public final class VersionMetaMerger {

    private VersionMetaMerger() {
    }

    public static VersionMeta merge(VersionMeta parent, VersionMeta child) {
        List<Library> libraries = mergeLibraries(parent.librariesOrEmpty(), child.librariesOrEmpty());
        VersionMeta.Arguments arguments = mergeArguments(parent.arguments(), child.arguments());
        VersionMeta.Downloads downloads = mergeDownloads(parent.downloads(), child.downloads());

        return new VersionMeta(
                child.id(),
                child.type() != null ? child.type() : parent.type(),
                child.mainClass() != null && !child.mainClass().isBlank() ? child.mainClass() : parent.mainClass(),
                child.assets() != null ? child.assets() : parent.assets(),
                child.assetIndex() != null ? child.assetIndex() : parent.assetIndex(),
                downloads,
                child.javaVersion() != null ? child.javaVersion() : parent.javaVersion(),
                libraries,
                arguments,
                child.minecraftArguments() != null ? child.minecraftArguments() : parent.minecraftArguments(),
                child.logging() != null && child.logging().client() != null
                        ? child.logging()
                        : parent.logging(),
                parent.inheritsFrom(),
                child.releaseTime() != null ? child.releaseTime() : parent.releaseTime(),
                child.time() != null ? child.time() : parent.time()
        );
    }

    private static List<Library> mergeLibraries(List<Library> parent, List<Library> child) {
        Map<String, Library> merged = new LinkedHashMap<>();
        for (Library library : parent) {
            merged.put(key(library), library);
        }
        for (Library library : child) {
            merged.put(key(library), library);
        }
        return new ArrayList<>(merged.values());
    }

    private static String key(Library library) {
        try {
            MavenPath path = library.coordinate();
            return path.group() + ":" + path.artifact() + ":"
                    + (path.classifier() == null ? "" : path.classifier());
        } catch (RuntimeException e) {
            return library.name();
        }
    }

    private static VersionMeta.Arguments mergeArguments(VersionMeta.Arguments parent, VersionMeta.Arguments child) {
        if (parent == null && child == null) {
            return null;
        }
        List<Object> game = new ArrayList<>();
        List<Object> jvm = new ArrayList<>();
        if (parent != null) {
            game.addAll(parent.gameOrEmpty());
            jvm.addAll(parent.jvmOrEmpty());
        }
        if (child != null) {
            game.addAll(child.gameOrEmpty());
            jvm.addAll(child.jvmOrEmpty());
        }
        return new VersionMeta.Arguments(game, jvm);
    }

    private static VersionMeta.Downloads mergeDownloads(VersionMeta.Downloads parent, VersionMeta.Downloads child) {
        if (parent == null) {
            return child;
        }
        if (child == null) {
            return parent;
        }
        return new VersionMeta.Downloads(
                child.client() != null ? child.client() : parent.client(),
                child.server() != null ? child.server() : parent.server(),
                child.clientMappings() != null ? child.clientMappings() : parent.clientMappings(),
                child.serverMappings() != null ? child.serverMappings() : parent.serverMappings()
        );
    }
}
