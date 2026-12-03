package gg.grove.launcher.game.launch;

import gg.grove.launcher.crash.CrashAnalysis;

public interface GameEventSink {

    void gameStarted(String instanceId, long pid);

    void gameLog(String instanceId, String line);

    void gameExited(String instanceId, int exitCode, CrashAnalysis crash);

    default void progress(String instanceId, String stage, int done, int total, String detail) {
    }
}
