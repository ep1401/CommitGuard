package io.github.eventguard;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

record Points(int awards, int total) {
    boolean creditedOnce() {
        return awards == 1 && total == 7;
    }

    static final class Database implements EventGuard.Fixture<Points> {
        private final boolean unsafe;

        Database() { this(false); }

        Database(boolean unsafe) {
            this.unsafe = unsafe;
        }

        @Override
        public void seed(Connection db, String run, UUID event) throws SQLException {
            try (var sql = db.createStatement()) {
                sql.execute("create table if not exists unsafe_awards(order_id uuid not null, points integer not null)");
                sql.execute("create table if not exists awards(order_id uuid primary key, points integer not null)");
            }
        }

        @Override
        public Points read(Connection db, String run, UUID event) throws SQLException {
            try (var query = db.prepareStatement(unsafe
                    ? "select count(*), sum(points) from unsafe_awards where order_id=?"
                    : "select count(*), sum(points) from awards where order_id=?")) {
                query.setObject(1, event);
                try (var row = query.executeQuery()) {
                    row.next();
                    return new Points(row.getInt(1), row.getInt(2));
                }
            }
        }
    }
}
