package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(EventGuard.class)
@Timeout(220)
class ReliabilityStress {
    @RepeatedTest(200)
    void verify(RepetitionInfo repetition, EventGuard guard) throws Exception {
        int index = repetition.getCurrentRepetition() - 1;
        boolean spring = index % 2 == 0;
        boolean unsafe = index / 2 % 10 == 9;
        var fixture = new Points.Database(unsafe);
        var jar = Path.of("../examples/rewards-test/target/rewards-test.jar");
        var app = spring ? TestApplication.spring(jar, fixture) : TestApplication.explicit(jar, fixture);
        var mode = (spring ? "AUTO_" : "REFERENCE_") + index + (unsafe ? "_UNSAFE" : "_SAFE");
        var report = guard.scenario(mode, app).publish("7")
                .afterCommit(Points::creditedOnce).verify("single award", Points::creditedOnce)
                .expect(unsafe ? Scenario.Outcome.INVARIANT_VIOLATION : Scenario.Outcome.PASSED);
        assertEquals(new Points(unsafe ? 2 : 1, unsafe ? 14 : 7), report.actual());
        assertEquals(report.beforeKill(), report.afterKill());
        assertEquals(137L, report.death().exit());
        assertEquals(report.checkpoint().record(), report.replay().record());
        assertNotEquals(report.checkpoint().instance(), report.replay().instance());
        assertNull(report.cleanupFailure());
    }
}
