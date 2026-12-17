package io.github.eventguard;

import com.github.dockerjava.api.command.CreateContainerCmd;

/** Share the package-private local-only guard with the Spring boundary tests. */
public final class TestDocker {
    private TestDocker() {}

    public static void check() {
        LocalDocker.check();
    }

    public static void loopback(CreateContainerCmd cmd) {
        LocalDocker.loopback(cmd);
    }
}
