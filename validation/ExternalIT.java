package io.github.eventguard;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(EventGuard.class)
class ExternalIT {
    static final UUID ID = UUID.fromString("840ba9da-b09e-497b-9050-982fa8189e88");
    static final String VALUE = """
            {"eventId":"%s","orderId":"%s","occurredAt":"2026-01-01T00:00:00Z",
             "customerId":"36801fff-75c8-44a0-8685-3a6683cb5112","totalAmount":12.00,"currency":"USD",
             "items":[{"productId":"SKU-001","quantity":3,"unitPrice":4.00}]}
            """.formatted(ID, ID);

    record Effect(int available, int reservations, int quantity, int processed) {
        boolean appliedOnce() {
            return equals(new Effect(497, 1, 3, 1));
        }
    }

    static class Database implements EventGuard.Fixture<Effect> {
        public void seed(Connection db, String run, UUID event) {
            // Upstream Flyway migration creates the domain schema and seeds 500 units.
        }

        public Effect read(Connection db, String run, UUID event) throws Exception {
            try (var query = db.prepareStatement("""
                    select quantity_available,
                      (select count(*) from inventory_reservations where order_id=? and product_id=p.product_id),
                      (select sum(quantity) from inventory_reservations where order_id=? and product_id=p.product_id),
                      (select count(*) from processed_events where event_id=?)
                    from products p where product_id=?
                    """)) {
                for (int i = 1; i <= 3; i++) query.setObject(i, ID);
                query.setString(4, "SKU-001");
                try (var result = query.executeQuery()) {
                    if (!result.next()) throw new IllegalStateException("Seed stock missing");
                    return new Effect(result.getInt(1), result.getInt(2), result.getInt(3), result.getInt(4));
                }
            }
        }
    }

    @Test
    @Timeout(240)
    void reserveOnce(EventGuard guard) throws Exception {
        var app = TestApplication.explicit(Path.of("../external/target/inventory-service-0.0.1-SNAPSHOT.jar"),
                new Database());
        guard.scenario("EXTERNAL", app).publish(VALUE).afterCommit(Effect::appliedOnce)
                .verify("single reservation", Effect::appliedOnce).assertPassed();
    }
}
