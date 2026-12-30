package dev.ledger.outbox;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class OutboxRepository {
    private final JdbcClient jdbc;

    public OutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<OutboxEvent> findUnsent(){
        return jdbc.sql("""
                        SELECT id, transfer_id, payload
                        FROM outbox_events
                        WHERE published_at IS NULL
                        ORDER BY created_at
                        LIMIT 1000
                        FOR UPDATE SKIP LOCKED
                        """)
                .query(OutboxEvent.class)
                .list();
    }

    public void markAsSent(UUID id){
        jdbc.sql("""
                UPDATE outbox_events
                SET published_at = now()
                WHERE id = :id
                """)
                .param("id", id)
                .update();
    }
}
