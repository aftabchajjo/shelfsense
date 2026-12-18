package com.expirytrack.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

// Older databases stored whole-number quantities in a column called "quantity".
// This copies them into the new "qty" column. On a brand new database every step is simply skipped.
@Component
public class DataFixer implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public DataFixer(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void run(ApplicationArguments args) {
        List<String> steps = List.of(
                "ALTER TABLE stock_events ALTER COLUMN quantity DROP NOT NULL",
                "ALTER TABLE items ALTER COLUMN quantity DROP NOT NULL",
                "UPDATE items SET qty = quantity WHERE qty IS NULL",
                "UPDATE stock_events SET qty = quantity WHERE qty IS NULL",
                "UPDATE items SET unit = 'pcs' WHERE unit IS NULL",
                "UPDATE stock_events SET unit = 'pcs' WHERE unit IS NULL");
        for (String sql : steps) {
            try {
                jdbc.update(sql);
            } catch (Exception ignored) {
                // the old column does not exist on a new database: nothing to fix
            }
        }
    }
}
