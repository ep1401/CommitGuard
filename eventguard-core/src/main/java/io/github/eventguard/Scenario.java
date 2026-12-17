package io.github.eventguard;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Single-use, single-caller crash scenario. The engine owns the trial once execution starts. */
public final class Scenario<T> {
    public enum Outcome {
        PASSED, INVARIANT_VIOLATION, CHECKPOINT_UNREACHED, FAULT_NOT_EXECUTED,
        RESTART_FAILED, RECOVERY_TIMEOUT, INFRASTRUCTURE_FAILURE
    }

    public enum Experiment {
        AFTER_COMMIT, BEFORE_COMMIT, AFTER_OFFSET, DUPLICATE;

        public boolean advancesFirst() {
            return this == AFTER_OFFSET || this == DUPLICATE;
        }
    }

    public enum Stage {
        CREATED, STARTING, PUBLISHING, CHECKPOINT, BEFORE_KILL, INJECTING, AFTER_KILL,
        RESTARTING, REPLAY, RECOVERING, VERIFYING, CLEANING, COMPLETE, FAILED, FIRST_PROGRESS, SECOND_PUBLICATION, SECOND_DELIVERY
    }

    public record Hit(String instance, String record, String attempt, Instant observed) {}
    public record Death(String instance, long exit, boolean stopped, boolean oomKilled) {}

    public interface Application extends AutoCloseable {
        String start() throws Exception;
        String publish() throws Exception;
        String restart() throws Exception;
        @Override void close() throws Exception;
    }

    public interface Checkpoints {
        Hit await() throws Exception;
    }

    public interface Fault {
        Death kill() throws Exception;
    }

    public interface Recovery {
        boolean awaitRecovery() throws Exception;
    }

    /** Implementations own a fresh process and must reject cancellation and stale evidence. */
    public interface Trial<T> extends Application, Checkpoints, Fault, Recovery {
        T snapshot() throws Exception;
    }

    /** Offset-sensitive experiments require a confirmed first position and a second publication. */
    public interface Sequence<T> extends Trial<T> {
        boolean firstProgress() throws Exception;
        String publishNext() throws Exception;
    }

    @FunctionalInterface
    public interface Invariant<T> {
        boolean holds(T observation) throws Exception;
    }

    public record Report<T>(Outcome result, Map<Stage, Instant> timeline, Stage failedAt,
                            String failureClass, String cleanupFailure, Hit checkpoint, Death death,
                            Hit replay, T beforeKill, T afterKill, T actual, Map<String, Boolean> checks,
                            long elapsedMillis, long recoveryMillis, Experiment experiment, Hit secondDelivery) {
        public void assertPassed() {
            if (result != Outcome.PASSED) {
                throw new AssertionError(result + " at " + failedAt + " " + checks + " " + failureClass);
            }
        }
    }

    private final Trial<T> trial;
    private final Experiment experiment;
    private final Invariant<T> committed;
    private final Map<String, Invariant<T>> invariants = new LinkedHashMap<>();
    private final Map<Stage, Instant> timeline = new LinkedHashMap<>();
    private Duration timeout = Duration.ofMinutes(3);
    private Duration cleanup = Duration.ofSeconds(20);
    private boolean claimed;
    private Stage stage = Stage.CREATED;
    private long deadline;

    private Scenario(Trial<T> trial, Invariant<T> committed, Experiment experiment) {
        this.experiment = Objects.requireNonNull(experiment);
        this.trial = Objects.requireNonNull(trial);
        this.committed = Objects.requireNonNull(committed);
    }

    /** The commit witness is evaluated independently on both sides of process death. */
    public static <T> Scenario<T> afterCommit(Trial<T> trial, Invariant<T> committed) {
        return new Scenario<>(trial, committed, Experiment.AFTER_COMMIT);
    }

    public static <T> Scenario<T> run(Sequence<T> trial, Experiment experiment, Invariant<T> witness) {
        return new Scenario<>(trial, witness, experiment);
    }

    public synchronized Scenario<T> verify(String name, Invariant<T> invariant) {
        if (claimed) throw new IllegalStateException("Scenario already started");
        if (name.isBlank() || invariants.putIfAbsent(name, Objects.requireNonNull(invariant)) != null) {
            throw new IllegalArgumentException("Provide a unique nonblank invariant name");
        }
        return this;
    }

    public synchronized Scenario<T> limits(Duration execution, Duration shutdown) {
        if (claimed) throw new IllegalStateException("Scenario already started");
        if (execution.toNanos() <= 0 || shutdown.toNanos() < 1_000_000) {
            throw new IllegalArgumentException("Positive execution and at least 1 ms shutdown required");
        }
        timeout = execution;
        cleanup = shutdown;
        return this;
    }

    static boolean permits(Stage from, Stage to) {
        if (to == Stage.CLEANING) {
            return from != Stage.COMPLETE && from != Stage.FAILED && from != Stage.CLEANING;
        }
        return switch (from) {
            case CREATED -> to == Stage.STARTING;
            case STARTING -> to == Stage.PUBLISHING;
            case PUBLISHING -> to == Stage.CHECKPOINT;
            case CHECKPOINT -> to == Stage.BEFORE_KILL || to == Stage.FIRST_PROGRESS;
            case FIRST_PROGRESS -> to == Stage.BEFORE_KILL || to == Stage.SECOND_PUBLICATION;
            case BEFORE_KILL -> to == Stage.INJECTING;
            case INJECTING -> to == Stage.AFTER_KILL;
            case AFTER_KILL -> to == Stage.RESTARTING;
            case RESTARTING -> to == Stage.REPLAY || to == Stage.SECOND_PUBLICATION;
            case SECOND_PUBLICATION -> to == Stage.SECOND_DELIVERY;
            case SECOND_DELIVERY, REPLAY -> to == Stage.RECOVERING;
            case RECOVERING -> to == Stage.VERIFYING;
            case VERIFYING, FAILED, COMPLETE -> false;
            case CLEANING -> to == Stage.COMPLETE || to == Stage.FAILED;
        };
    }

    private void enter(Stage next) {
        if (!permits(stage, next)) {
            throw new IllegalStateException(stage + " -> " + next);
        }
        stage = next;
        timeline.put(stage, Instant.now());
    }

    private <R> R call(Callable<R> action) throws Exception {
        if (stage != Stage.CLEANING && deadline - System.nanoTime() <= 0) {
            throw new TimeoutException();
        }
        var task = new FutureTask<>(action);
        Thread worker = Thread.startVirtualThread(task);
        try {
            R result = task.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (deadline - System.nanoTime() <= 0) {
                throw new TimeoutException();
            }
            return result;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw e;
        } finally {
            if (!task.isDone()) {
                if (stage == Stage.CLEANING) {
                    // Still enter close if the deadline expired before the worker was scheduled.
                    worker.interrupt();
                } else {
                    task.cancel(true);
                }
            }
        }
    }

    private static Outcome classify(Stage stage, Throwable error) {
        return switch (stage) {
            case CHECKPOINT -> Outcome.CHECKPOINT_UNREACHED;
            case INJECTING -> Outcome.FAULT_NOT_EXECUTED;
            case RESTARTING -> Outcome.RESTART_FAILED;
            case REPLAY, RECOVERING, FIRST_PROGRESS, SECOND_DELIVERY -> error instanceof TimeoutException
                    ? Outcome.RECOVERY_TIMEOUT : Outcome.INFRASTRUCTURE_FAILURE;
            default -> Outcome.INFRASTRUCTURE_FAILURE;
        };
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalStateException("Invalid scenario evidence");
        }
    }

    private static void validate(Hit hit, String instance, String record) {
        require(instance.equals(hit.instance()) && record.equals(hit.record())
                && !hit.attempt().isBlank() && hit.observed() != null);
    }

    /** Returns a classified report. Configuration mistakes fail before any resource is acquired. */
    public Report<T> execute() {
        synchronized (this) {
            if (claimed || invariants.isEmpty()) {
                throw new IllegalStateException("Use a fresh scenario with at least one invariant");
            }
            claimed = true;
        }
        var required = new LinkedHashMap<>(invariants);
        var checks = new LinkedHashMap<String, Boolean>();
        long start = System.nanoTime();
        deadline = start + timeout.toNanos();
        timeline.put(stage, Instant.now());
        Outcome result = Outcome.INFRASTRUCTURE_FAILURE;
        Stage failedAt = null;
        String failure = null;
        String cleanupFailure = null;
        Hit checkpoint = null;
        Hit replay = null;
        Hit second = null;
        Death death = null;
        T before = null;
        T after = null;
        T actual = null;
        long recoveryMillis = 0;
        boolean interrupted = false;
        try {
            enter(Stage.STARTING);
            String original = call(trial::start);
            require(!original.isBlank());
            enter(Stage.PUBLISHING);
            String record = call(trial::publish);
            require(!record.isBlank());
            enter(Stage.CHECKPOINT);
            checkpoint = call(trial::await);
            validate(checkpoint, original, record);
            if (experiment.advancesFirst()) {
                enter(Stage.FIRST_PROGRESS);
                if (!call(((Sequence<?>) trial)::firstProgress)) {
                    throw new TimeoutException("First record did not advance");
                }
            }
            String recipient = original;
            long restart;
            if (experiment == Experiment.DUPLICATE) {
                before = Objects.requireNonNull(call(trial::snapshot));
                witness(before);
                restart = System.nanoTime();
            } else {
                enter(Stage.BEFORE_KILL);
                before = Objects.requireNonNull(call(trial::snapshot));
                witness(before);
                enter(Stage.INJECTING);
                death = call(trial::kill);
                require(original.equals(death.instance()) && death.stopped()
                        && death.exit() == 137 && !death.oomKilled());
                enter(Stage.AFTER_KILL);
                after = Objects.requireNonNull(call(trial::snapshot));
                witness(after);
                enter(Stage.RESTARTING);
                restart = System.nanoTime();
                recipient = call(trial::restart);
                require(!recipient.isBlank() && !original.equals(recipient));
            }
            if (experiment.advancesFirst()) {
                enter(Stage.SECOND_PUBLICATION);
                String next = call(((Sequence<?>) trial)::publishNext);
                require(!next.isBlank() && !next.equals(record));
                enter(Stage.SECOND_DELIVERY);
                second = call(trial::await);
                validate(second, recipient, next);
                require(!second.attempt().equals(checkpoint.attempt()));
            } else {
                enter(Stage.REPLAY);
                replay = call(trial::await);
                validate(replay, recipient, record);
                require(!checkpoint.attempt().equals(replay.attempt()));
            }
            enter(Stage.RECOVERING);
            if (!call(trial::awaitRecovery)) {
                throw new TimeoutException();
            }
            recoveryMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - restart);
            enter(Stage.VERIFYING);
            T observation = Objects.requireNonNull(call(trial::snapshot));
            actual = observation;
            for (var entry : required.entrySet()) {
                checks.put(entry.getKey(), call(() -> entry.getValue().holds(observation)));
            }
            result = checks.containsValue(false) ? Outcome.INVARIANT_VIOLATION : Outcome.PASSED;
        } catch (Exception | AssertionError e) {
            interrupted = e instanceof InterruptedException;
            failedAt = stage;
            failure = e.getClass().getName();
            result = classify(stage, e);
        } finally {
            enter(Stage.CLEANING);
            interrupted |= Thread.interrupted();
            deadline = System.nanoTime() + cleanup.toNanos();
            try {
                call(() -> {
                    trial.close();
                    return null;
                });
            } catch (Exception | AssertionError e) {
                interrupted |= e instanceof InterruptedException;
                cleanupFailure = e.getClass().getName();
                if (failedAt == null) {
                    failedAt = stage;
                }
                result = Outcome.INFRASTRUCTURE_FAILURE;
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        enter(failedAt == null ? Stage.COMPLETE : Stage.FAILED);
        var history = Collections.unmodifiableMap(new LinkedHashMap<>(timeline));
        return new Report<>(result, history, failedAt, failure, cleanupFailure,
                checkpoint, death, replay, before, after, actual, Collections.unmodifiableMap(checks),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), recoveryMillis, experiment, second);
    }

    private void witness(T value) throws Exception {
        require(call(() -> committed.holds(value)));
    }
}
