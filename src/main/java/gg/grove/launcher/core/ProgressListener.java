package gg.grove.launcher.core;

/**
 * Progress is reported from worker threads. Implementations that touch the UI
 * must marshal to their own thread.
 */
public interface ProgressListener {

    void onProgress(String stage, int done, int total, String detail);

    default void onLog(String line) {
    }

    ProgressListener NONE = (stage, done, total, detail) -> {
    };
}
