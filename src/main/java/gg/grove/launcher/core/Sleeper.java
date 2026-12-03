package gg.grove.launcher.core;

import java.time.Duration;

@FunctionalInterface
public interface Sleeper {

    void sleep(Duration duration) throws InterruptedException;

    static Sleeper real() {
        return duration -> Thread.sleep(duration.toMillis());
    }

    static Sleeper none() {
        return duration -> {
        };
    }
}
