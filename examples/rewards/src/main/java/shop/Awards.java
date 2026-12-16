package shop;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Awards {
    private final JdbcTemplate jdbc;

    public Awards(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void credit(UUID order, int points) {
        jdbc.update("insert into awards(order_id, points) values (?, ?) on conflict (order_id) do nothing",
                order, points);
    }
}
