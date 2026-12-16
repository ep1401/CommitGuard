package io.github.eventguard;

import static io.github.eventguard.Scenario.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(EventGuard.class)
@Timeout(420)
class CrashIT {
    private static final Path PAYMENT = Path.of("../examples/payment/target/payment.jar");
    private static final Path INVENTORY = Path.of("../examples/inventory/target/inventory.jar");

    @Test
    void pairedCrash(EventGuard guard) throws Exception {
        for (String mode : new String[]{"UNSAFE", "IDEMPOTENT"}) {
            boolean unsafe = mode.equals("UNSAFE");
            int markers = unsafe ? 0 : 1;
            var report = guard.afterCommit(mode, PAYMENT, "100.00", new Ledger(),
                            state -> state.matches(900, 1, markers))
                    .verify("balance 900 and one debit", state -> state.matches(900, 1, markers))
                    .expect(unsafe ? INVARIANT_VIOLATION : PASSED);
            assertTrue(report.actual().matches(unsafe ? 800 : 900, unsafe ? 2 : 1, markers));
            assertEquals(report.beforeKill(), report.afterKill());
            assertEquals(137, report.death().exit());
            assertNotEquals(report.checkpoint().instance(), report.replay().instance());
            assertEquals(report.checkpoint().record(), report.replay().record());
        }
    }

    @Test
    void reserveStockOnce(EventGuard guard) throws Exception {
        guard.afterCommit("INVENTORY", INVENTORY, "3", new Stock(), Stock.Snapshot::committed)
                .verify("one reservation", Stock.Snapshot::committed)
                .verify("stock conserved", s -> s.available() + s.reserved() == 10)
                .assertPassed();
    }

    @Test
    void missingCheckpointCannotPass(EventGuard guard) throws Exception {
        var report = guard.afterCommit("INVALID_INPUT", INVENTORY, "invalid", new Stock(), Stock.Snapshot::committed)
                .verify("unreachable", state -> true)
                .expect(CHECKPOINT_UNREACHED);
        assertNull(report.death());
        assertTrue(report.checks().isEmpty());
    }

    @Test
    void badWitnessPreventsKill(EventGuard guard) throws Exception {
        var report = guard.afterCommit("BAD_WITNESS", INVENTORY, "3", new Stock(), state -> state.available() == 6)
                .verify("unreachable", state -> true)
                .expect(INFRASTRUCTURE_FAILURE);
        assertEquals(Scenario.Stage.BEFORE_KILL, report.failedAt());
        assertEquals(7, report.beforeKill().available());
        assertNull(report.death());
        assertTrue(report.checks().isEmpty());
    }

    private static final Path REWARDS = Path.of("../examples/rewards-test/target/rewards-test.jar");
    private static final TestApplication<Points> AUTO = TestApplication.spring(REWARDS, new Points.Database());
    private static final TestApplication<Points> REFERENCE = TestApplication.explicit(REWARDS, new Points.Database());

    @Test
    void sameCommitBoundary(EventGuard guard) throws Exception {
        var automatic = guard.scenario("AUTO", AUTO).publish("7")
                .afterCommit(Points::creditedOnce)
                .verify("single award", Points::creditedOnce)
                .assertPassed();
        var explicit = guard.scenario("REFERENCE", REFERENCE).publish("7")
                .afterCommit(Points::creditedOnce)
                .verify("single award", Points::creditedOnce)
                .assertPassed();
        assertEquals(explicit.beforeKill(), automatic.beforeKill());
        assertEquals(explicit.afterKill(), automatic.afterKill());
        assertEquals(explicit.actual(), automatic.actual());
        assertEquals(explicit.death().exit(), automatic.death().exit());
    }

    @Test
    void rejectsAutoCommitBeforePublishing(EventGuard guard) throws Exception {
        var result = guard.scenario("BAD_CONFIG", AUTO).publish("7")
                .afterCommit(Points::creditedOnce).verify("single award", Points::creditedOnce)
                .expect(INFRASTRUCTURE_FAILURE);
        assertEquals(Scenario.Stage.STARTING, result.failedAt());
        assertFalse(result.timeline().containsKey(Scenario.Stage.PUBLISHING));
    }

    @Test
    void failedReplacementCannotPass(EventGuard guard) throws Exception {
        var result = guard.scenario("RESTART_FAIL", AUTO).publish("7")
                .afterCommit(Points::creditedOnce).verify("single award", Points::creditedOnce)
                .expect(RESTART_FAILED);
        assertEquals(137, result.death().exit());
        assertNull(result.replay());
        assertTrue(result.checks().isEmpty());
    }

    @Test
    void replayWithoutProgressCannotPass(EventGuard guard) throws Exception {
        var result = guard.scenario("NO_PROGRESS", REFERENCE).publish("7")
                .afterCommit(Points::creditedOnce).recoveryWithin(java.time.Duration.ofSeconds(2))
                .verify("single award", Points::creditedOnce)
                .expect(RECOVERY_TIMEOUT);
        assertEquals(Scenario.Stage.RECOVERING, result.failedAt());
        assertNotNull(result.replay());
        assertTrue(result.checks().isEmpty());
    }

    @Test
    void cleanupDeathIsNotInjectedDeath(EventGuard guard) {
        var trial = guard.trial("LOST_ORIGINAL", AUTO, "7");
        var result = Scenario.afterCommit(trial, points -> {
            trial.close();
            return points.creditedOnce();
        }).verify("single award", Points::creditedOnce).execute();
        assertEquals(FAULT_NOT_EXECUTED, result.result());
        assertEquals(Scenario.Stage.INJECTING, result.failedAt());
        assertNotNull(result.checkpoint());
        assertNull(result.death());
        assertNull(result.cleanupFailure());
        assertTrue(result.checks().isEmpty());
    }

    @Test
    void bothObserversDetectDoubleCredit(EventGuard guard) throws Exception {
        for (boolean spring : new boolean[]{true, false}) {
            var fixture = new Points.Database(true);
            var app = spring ? TestApplication.spring(REWARDS, fixture) : TestApplication.explicit(REWARDS, fixture);
            var report = guard.scenario(spring ? "AUTO_UNSAFE" : "REFERENCE_UNSAFE", app)
                    .publish("7").afterCommit(Points::creditedOnce)
                    .verify("single award", Points::creditedOnce).expect(INVARIANT_VIOLATION);
            assertEquals(new Points(2, 14), report.actual());
            assertEquals(report.beforeKill(), report.afterKill());
        }
    }

    @Test
    void crashWithPendingWrite(EventGuard guard) throws Exception {
        var report = guard.scenario("PENDING", REFERENCE).publish("7")
                .at(Scenario.Experiment.BEFORE_COMMIT, state -> state.equals(new Points(0, 0)))
                .verify("one committed credit after replay", Points::creditedOnce).assertPassed();
        assertEquals(report.beforeKill(), report.afterKill());
        assertEquals(report.checkpoint().record(), report.replay().record());
    }

    @Test
    void crashAfterOffsetUsesProbe(EventGuard guard) throws Exception {
        var report = guard.scenario("OFFSET", REFERENCE).publish("7")
                .at(Scenario.Experiment.AFTER_OFFSET, Points::creditedOnce)
                .verify("original credit intact", Points::creditedOnce).assertPassed();
        assertNull(report.replay());
        assertNotEquals(report.checkpoint().instance(), report.secondDelivery().instance());
        assertNotEquals(key(report.checkpoint()), key(report.secondDelivery()));
    }

    @Test
    void businessDuplicateIsNotReplay(EventGuard guard) throws Exception {
        for (boolean unsafe : new boolean[]{false, true}) {
            var app = TestApplication.explicit(REWARDS, new Points.Database(unsafe));
            var report = guard.scenario(unsafe ? "DUP_UNSAFE" : "DUP_SAFE", app).publish("7")
                    .at(Scenario.Experiment.DUPLICATE, Points::creditedOnce)
                    .verify("only one business effect", Points::creditedOnce)
                    .expect(unsafe ? INVARIANT_VIOLATION : PASSED);
            assertEquals(unsafe ? new Points(2, 14) : new Points(1, 7), report.actual());
            assertNull(report.death());
            assertNull(report.replay());
            assertEquals(report.checkpoint().instance(), report.secondDelivery().instance());
            assertEquals(key(report.checkpoint()), key(report.secondDelivery()));
            assertTrue(report.secondDelivery().record().contains("/0/1/"));
        }
    }

    private static String key(Scenario.Hit hit) {
        return hit.record().split("/")[3];
    }
}
