package gg.grove.launcher.core;

import java.net.URI;
import java.nio.file.Path;

public record DownloadTask(
        URI uri,
        Path target,
        String sha1,
        String sha512,
        long size,
        String label
) {
    public static DownloadTask of(URI uri, Path target, String sha1, long size, String label) {
        return new DownloadTask(uri, target, sha1, null, size, label);
    }
}
