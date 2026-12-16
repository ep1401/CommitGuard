package io.github.eventguard;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

final class Stock implements EventGuard.Fixture<Stock.Snapshot> {
    record Snapshot(int available, int reservations, int reserved) {
        boolean committed() {
            return available == 7 && reservations == 1 && reserved == 3;
        }
    }

    @Override
    public void seed(Connection connection, String run, UUID event) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    create table if not exists stock(sku text primary key,
                      available integer not null check(available >= 0));
                    create table if not exists reservations(sku text references stock,
                      reservation_id uuid, units integer not null check(units > 0),
                      primary key(sku,reservation_id))
                    """);
        }
        try (var insert = connection.prepareStatement("insert into stock values (?,10)")) {
            insert.setString(1, run);
            insert.executeUpdate();
        }
    }

    @Override
    public Snapshot read(Connection connection, String run, UUID event) throws SQLException {
        try (var query = connection.prepareStatement("""
                select available, count(reservation_id), coalesce(sum(units),0)
                from stock left join reservations using (sku)
                where sku=? and (reservation_id=? or reservation_id is null)
                group by available
                """)) {
            query.setString(1, run);
            query.setObject(2, event);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Missing SKU");
                }
                return new Snapshot(rows.getInt(1), rows.getInt(2), rows.getInt(3));
            }
        }
    }
}
