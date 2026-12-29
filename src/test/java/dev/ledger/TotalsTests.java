package dev.ledger;

import dev.ledger.totals.TotalsConsumer;
import dev.ledger.transfer.TransferCompleted;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
public class TotalsTests {

    @Autowired
    private TotalsConsumer consumer;

    @Autowired
    private JsonMapper json;

    @Autowired
    private JdbcClient jdbc;

    @Test
    public void repeatedEventCountedOnce() throws Exception {
        TransferCompleted event = new TransferCompleted(
                UUID.randomUUID(), UUID.randomUUID(), 1000, "GBP",
                Instant.parse("2020-01-01T10:00:00Z"));
        String message = json.writeValueAsString(event);

        consumer.receive(message);
        consumer.receive(message);

        long total = jdbc.sql("""
        SELECT total_minor
        FROM daily_totals
        WHERE day = '2020-01-01' AND currency = 'GBP'
        """)
                .query(Long.class)
                .single();

        int transfer_count = jdbc.sql("""
                                    SELECT transfer_count
                                    FROM daily_totals
                                    WHERE day = '2020-01-01' AND currency = 'GBP'
                                    """)
                .query(int.class)
                .single();

        assertEquals(1000, total);
        assertEquals(1, transfer_count);
    }
}
