package dev.ledger.account;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class EntryRepository {
    private final JdbcClient jdbc;

    public EntryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<EntryResponse> findEntries(UUID accountId, int page, int size){
        long offset = (long) page * size;
        return jdbc.sql("""
                        SELECT id, transfer_id, direction, amount_minor, created_at
                        FROM ledger_entries
                        WHERE account_id = :accountId
                        ORDER BY created_at DESC, id DESC
                        LIMIT :size OFFSET :offset
                        """)
                .param("accountId", accountId)
                .param("offset", offset)
                .param("size", size)
                .query(EntryResponse.class)
                .list();
    }
}
