package io.github.eventguard;

import static io.github.eventguard.Scenario.Outcome.*;
import static io.github.eventguard.Scenario.Stage.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScenarioTest implements Scenario.Trial<Integer> {
    @Test
    void configurationIsFrozenDuringExecution() {
        var scenario = Scenario.afterCommit(this, state -> true);
        scenario.verify("frozen", state -> {
            assertThrows(IllegalStateException.class, scenario::execute);
            assertThrows(IllegalStateException.class, () -> scenario.verify("late", ignored -> false));
            return true;
        }).execute().assertPassed();
    }

    String defect = "";
    boolean restarted;
    boolean closed;
    int reads;

    public String start() throws Exception {
        if (defect.equals("stall")) {
            new CountDownLatch(1).await();
        }
        return "first";
    }

    public String publish() {
        return "event";
    }

    public Scenario.Hit await() throws Exception {
        if (defect.equals(restarted ? "missingReplay" : "missing")) {
            throw new TimeoutException();
        }
        return new Scenario.Hit(defect.equals("stale") ? "old" : restarted ? "next" : "first",
                restarted && defect.equals("wrong") ? "other" : "event",
                restarted && !defect.equals("duplicate") ? "b" : "a", Instant.now());
    }

    public Scenario.Death kill() {
        return new Scenario.Death(defect.equals("foreign") ? "alien" : "first",
                defect.equals("halt") ? 70 : 137, !defect.equals("running"), defect.equals("oom"));
    }

    public String restart() {
        restarted = true;
        return defect.equals("same") ? "first" : "next";
    }

    public boolean awaitRecovery() {
        return !defect.equals("timeout");
    }

    public Integer snapshot() {
        reads++;
        return defect.equals("lost") && reads == 2 ? 0 : 1;
    }

    public void close() throws Exception {
        closed = true;
        if (defect.equals("cleanup")) {
            throw new IllegalStateException();
        }
        if (defect.equals("slowCleanup")) {
            new CountDownLatch(1).await();
        }
    }

    Scenario<Integer> scenario() {
        return Scenario.afterCommit(this, n -> n == 1).verify("one", n -> n == 1);
    }

    @ParameterizedTest
    @CsvSource({
        "stale,CHECKPOINT_UNREACHED", "missing,CHECKPOINT_UNREACHED", "foreign,FAULT_NOT_EXECUTED", "halt,FAULT_NOT_EXECUTED",
        "running,FAULT_NOT_EXECUTED", "oom,FAULT_NOT_EXECUTED", "same,RESTART_FAILED",
        "wrong,INFRASTRUCTURE_FAILURE", "duplicate,INFRASTRUCTURE_FAILURE",
        "missingReplay,RECOVERY_TIMEOUT", "timeout,RECOVERY_TIMEOUT", "lost,INFRASTRUCTURE_FAILURE",
        "cleanup,INFRASTRUCTURE_FAILURE"
    })
    void rejectsInvalidProof(String name, Scenario.Outcome expected) {
        defect = name;
        var report = scenario().execute();
        assertEquals(expected, report.result());
        assertTrue(closed);
        assertThrows(AssertionError.class, report::assertPassed);
        assertEquals(name.equals("cleanup"), report.actual() != null);
    }

    @Test
    void boundsWorkAndCleanup() {
        for (String name : new String[]{"stall", "slowCleanup"}) {
            var trial = new ScenarioTest();
            trial.defect = name;
            var limit = Duration.ofMillis(250);
            var report = assertTimeoutPreemptively(Duration.ofSeconds(3),
                    () -> trial.scenario().limits(limit, limit).execute());
            assertTrue(trial.closed);
            assertEquals(INFRASTRUCTURE_FAILURE, report.result());
            assertEquals(name.equals("stall") ? STARTING : CLEANING, report.failedAt());
        }
    }

    @Test
    void interruptionIsRestoredAfterCleanup() {
        Thread.currentThread().interrupt();
        try {
            defect = "stall";
            var report = scenario().execute();
            assertEquals(INFRASTRUCTURE_FAILURE, report.result());
            assertTrue(closed);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void runsEveryInvariantAndCloses() {
        var report = scenario().verify("two", n -> n == 2).execute();
        assertEquals(INVARIANT_VIOLATION, report.result());
        assertEquals(2, report.checks().size());
        assertTrue(closed);
        assertEquals(3, reads);
    }

    @Test
    void exceptionIsNotABusinessViolation() {
        var report = scenario().verify("error", n -> { throw new IllegalStateException(); }).execute();
        assertEquals(INFRASTRUCTURE_FAILURE, report.result());
        assertTrue(closed);
    }

    @Test
    void validatesConfigurationAndOrder() {
        assertFalse(Scenario.permits(CREATED, VERIFYING));
        assertFalse(Scenario.permits(COMPLETE, CLEANING));
        assertFalse(Scenario.permits(INJECTING, RESTARTING));
        assertThrows(IllegalStateException.class, () -> Scenario.afterCommit(this, n -> true).execute());
        assertThrows(IllegalArgumentException.class, () -> scenario().verify("one", n -> true));
        assertThrows(IllegalArgumentException.class, () -> scenario().limits(Duration.ZERO, Duration.ZERO));
        var plan = scenario();
        var report = plan.execute();
        report.assertPassed();
        assertEquals(13, report.timeline().size());
        assertTrue(closed);
        assertThrows(IllegalStateException.class, plan::execute);
    }

    private static class TwoRecords extends ScenarioTest implements Scenario.Sequence<Integer> {
        boolean advanced;
        boolean injected;

        public boolean firstProgress() {
            return !defect.equals("uncommitted");
        }

        public String publishNext() {
            advanced = true;
            return defect.equals("sameOffset") ? "event" : "second";
        }

        @Override
        public Scenario.Death kill() {
            injected = true;
            return super.kill();
        }

        @Override
        public Scenario.Hit await() throws Exception {
            if (!advanced) return super.await();
            return new Scenario.Hit(restarted && !defect.equals("oldProcess") ? "next" : "first",
                    defect.equals("reprocessed") ? "event" : "second",
                    defect.equals("sameAttempt") ? "a" : "b", Instant.now());
        }
    }

    @ParameterizedTest
    @CsvSource({"AFTER_OFFSET,uncommitted", "AFTER_OFFSET,oldProcess", "AFTER_OFFSET,reprocessed",
            "DUPLICATE,uncommitted", "DUPLICATE,sameOffset", "DUPLICATE,sameAttempt"})
    void noFalseSecondDelivery(Scenario.Experiment experiment, String error) {
        var trial = new TwoRecords();
        trial.defect = error;
        var report = Scenario.run(trial, experiment, state -> state == 1)
                .verify("unreachable", state -> true).execute();
        assertEquals(error.equals("uncommitted") ? RECOVERY_TIMEOUT : INFRASTRUCTURE_FAILURE, report.result());
        assertTrue(report.checks().isEmpty());
        assertNull(report.replay());
        assertEquals(experiment == Scenario.Experiment.AFTER_OFFSET && !error.equals("uncommitted"), trial.injected);
        assertTrue(trial.closed);
    }
}
