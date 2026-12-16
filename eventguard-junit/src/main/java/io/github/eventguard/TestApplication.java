package io.github.eventguard;

import java.nio.file.Path;
import java.util.Objects;

/** Immutable test application descriptor. Each scenario still creates fresh containers and identities. */
public record TestApplication<T>(Path jar, EventGuard.Fixture<T> fixture, Observation observation) {
    public enum Observation { EXPLICIT, SPRING }

    public TestApplication {
        Objects.requireNonNull(jar);
        Objects.requireNonNull(fixture);
        Objects.requireNonNull(observation);
    }

    public static <T> TestApplication<T> spring(Path jar, EventGuard.Fixture<T> fixture) {
        return new TestApplication<>(jar, fixture, Observation.SPRING);
    }

    public static <T> TestApplication<T> explicit(Path jar, EventGuard.Fixture<T> fixture) {
        return new TestApplication<>(jar, fixture, Observation.EXPLICIT);
    }
}
