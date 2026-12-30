package dev.ledger;

import dev.ledger.totals.TotalsConsumer;
import dev.ledger.transfer.TransferCompleted;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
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

    @Autowired
    private KafkaTemplate<String, String> kafka;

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

    @Test
    public void eventIsCountedAfterDatabaseProblem() throws Exception {
        TransferCompleted event = new TransferCompleted(
                UUID.randomUUID(), UUID.randomUUID(), 1000, "GBP",
                Instant.parse("2020-01-02T10:00:00Z"));

        // Hide the table so that counting the event fails. It has to be longer than 5 seconds,
        // because that is when Kafka's default settings would give up on the event.
        jdbc.sql("ALTER TABLE daily_totals RENAME TO daily_totals_hidden").update();
        try {
            kafka.send("transfers", json.writeValueAsString(event)).get();
            Thread.sleep(8000);
        } finally {
            jdbc.sql("ALTER TABLE daily_totals_hidden RENAME TO daily_totals").update();
        }

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            long counted = jdbc.sql("""
                    SELECT COALESCE(SUM(transfer_count), 0)
                    FROM daily_totals
                    WHERE day = '2020-01-02' AND currency = 'GBP'
                    """)
                    .query(Long.class)
                    .single();
            assertEquals(1, counted);
        });
    }
}
