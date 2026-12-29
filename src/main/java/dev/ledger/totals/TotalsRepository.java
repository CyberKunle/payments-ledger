package dev.ledger.totals;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.UUID;

@Repository
public class TotalsRepository {

    private final JdbcClient jdbc;

    public TotalsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean markAsProcessed(UUID eventId) {
        int added = jdbc.sql("""
            INSERT INTO processed_events (event_id)
            VALUES (:eventId)
            ON CONFLICT DO NOTHING
            """)
                .param("eventId", eventId)
                .update();

        return added == 1;
    }

    public void addToTotal(LocalDate day, String currency, long amountMinor){
        jdbc.sql("""
                INSERT INTO daily_totals (day, currency, transfer_count, total_minor)
                VALUES (:day, :currency, 1, :amountMinor)
                ON CONFLICT (day, currency) DO UPDATE
                SET transfer_count = daily_totals.transfer_count + 1,
                    total_minor = daily_totals.total_minor + :amountMinor
                """)
                .param("day", day)
                .param("currency", currency)
                .param("amountMinor", amountMinor)
                .update();
    }
}
