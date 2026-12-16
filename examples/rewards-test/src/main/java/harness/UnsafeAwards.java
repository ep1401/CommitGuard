package harness;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import shop.Awards;

/** Negative control. No constraint or conflict handling protects this write. */
class UnsafeAwards extends Awards {
    private final JdbcTemplate jdbc;

    UnsafeAwards(JdbcTemplate jdbc) {
        super(jdbc);
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void credit(UUID order, int points) {
        jdbc.update("insert into unsafe_awards(order_id, points) values (?, ?)", order, points);
    }
}
