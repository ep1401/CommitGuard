package store;

import io.github.eventguard.EventGuard;
import io.github.eventguard.Scenario;
import io.github.eventguard.TestApplication;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(EventGuard.class)
class ReceiptsIT implements EventGuard.Fixture<ReceiptsIT.Total> {
    public record Total(int rows, int amount) {}

    @Override
    public void seed(Connection db, String run, UUID key) throws SQLException {
        try (var sql = db.createStatement()) {
            sql.execute("create table if not exists receipts(order_id uuid, amount integer, dedup_key uuid unique)");
        }
    }

    @Override
    public Total read(Connection db, String run, UUID key) throws SQLException {
        try (var sql = db.prepareStatement("select count(*), sum(amount) from receipts where order_id=?")) {
            sql.setObject(1, key);
            try (var row = sql.executeQuery()) {
                row.next();
                return new Total(row.getInt(1), row.getInt(2));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void replay(boolean protectedOrder, EventGuard guard) throws Exception {
        var application = TestApplication.spring(Path.of("target/receipts.jar"), this);
        var once = new Total(1, 25);
        var result = guard.scenario(Boolean.toString(protectedOrder), application)
                .publish("25").afterCommit(once::equals)
                .verify("one receipt", once::equals)
                .expect(protectedOrder ? Scenario.Outcome.PASSED : Scenario.Outcome.INVARIANT_VIOLATION);
        assertEquals(protectedOrder ? once : new Total(2, 50), result.actual());
    }
}
