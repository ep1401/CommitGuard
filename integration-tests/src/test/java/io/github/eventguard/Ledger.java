package io.github.eventguard;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

final class Ledger implements EventGuard.Fixture<Ledger.Snapshot> {
    record Snapshot(BigDecimal balance, int entries, int markers) {
        boolean matches(int dollars, int count, int expectedMarkers) {
            return balance.compareTo(BigDecimal.valueOf(dollars)) == 0
                    && entries == count && markers == expectedMarkers;
        }
    }

    @Override
    public void seed(Connection connection, String run, UUID event) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    create table if not exists accounts(account_id text primary key, balance numeric(14,2) not null);
                    create table if not exists ledger_entries(entry_id bigint generated always as identity primary key,
                      payment_id uuid not null, account_id text references accounts,
                      amount numeric(14,2) not null check(amount > 0), created_at timestamptz default now());
                    create table if not exists processed_events(consumer_id text, event_id uuid,
                      processed_at timestamptz default now(), primary key(consumer_id,event_id))
                    """);
        }
        try (var insert = connection.prepareStatement("insert into accounts values (?,1000)")) {
            insert.setString(1, run);
            insert.executeUpdate();
        }
    }

    @Override
    public Snapshot read(Connection connection, String run, UUID payment) throws SQLException {
        try (var query = connection.prepareStatement("""
                select balance,
                  (select count(*) from ledger_entries where account_id=a.account_id
                     and payment_id=? and amount=100),
                  (select count(*) from processed_events where consumer_id=a.account_id and event_id=?)
                from accounts a where account_id=?
                """)) {
            query.setObject(1, payment);
            query.setObject(2, payment);
            query.setString(3, run);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Missing account");
                }
                return new Snapshot(rows.getBigDecimal(1), rows.getInt(2), rows.getInt(3));
            }
        }
    }
}
